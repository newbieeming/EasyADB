package me.newbieeming.screen.file

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.FileListingService
import com.android.ddmlib.IDevice
import com.android.ddmlib.TimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DevicePathType
import java.lang.reflect.Proxy
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileViewModelTest {
    @Test
    fun openingAFileUsesItsParentAndOpeningADirectoryKeepsItsPath() = runBlocking<Unit> {
        val file = "/product/priv-app/SettingsIntelligence/SettingsIntelligence.apk"
        val parent = "/product/priv-app/SettingsIntelligence"
        val device = fakeDevice()
        val entry = DeviceFileEntry(
            "SettingsIntelligence.apk", file, "-rw-r--r--", "1",
            "2026-12-13", "01:00", FileListingService.TYPE_FILE
        )
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                MutableStateFlow(device),
                readPathType = { target, path ->
                    assertTrue(target === device)
                    when (path) {
                        file -> DevicePathType.File
                        "/product/priv-app" -> DevicePathType.Directory
                        else -> DevicePathType.Missing
                    }
                }
            ) { target, path ->
                assertTrue(target === device)
                assertTrue(path != file, "A file path cannot be passed to the directory reader")
                if (path == parent) listOf(entry) else emptyList()
            }
        }
        try {
            withTimeout(5_000) {
                viewModel.uiState.first { it.device === device && !it.isLoading }
                withContext(Dispatchers.Main) { viewModel.onEvent(FileUiEvent.Navigation.OpenPath(file)) }
                val opened = viewModel.uiState.first { it.children == listOf(entry) && !it.isLoading }
                assertEquals(parent, opened.parentPath)
                assertEquals(null, opened.listingError)

                withContext(Dispatchers.Main) { viewModel.onEvent(FileUiEvent.Navigation.OpenPath("$parent/absent.apk")) }
                val missing = viewModel.uiState.first { it.toast.contains("absent.apk") }
                assertEquals(parent, missing.parentPath)
                assertEquals(listOf(entry), missing.children)

                withContext(Dispatchers.Main) { viewModel.onEvent(FileUiEvent.Navigation.OpenPath("/product/priv-app/")) }
                viewModel.uiState.first { it.parentPath == "/product/priv-app" && !it.isLoading }
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun fileViewModelScopeRunsOnTheSwingEventThread() = runBlocking {
        val viewModel = FileViewModel()
        val scope = viewModel.viewModelScope
        try {
            val isEventThread = withTimeout(5_000) {
                scope.async { SwingUtilities.isEventDispatchThread() }.await()
            }
            assertTrue(isEventThread)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun openingThePageUsesTheInitialListingAndReturningRefreshes() = runBlocking<Unit> {
        val pending = Channel<CompletableDeferred<List<DeviceFileEntry>>>(Channel.UNLIMITED)
        val device = fakeDevice()
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(MutableStateFlow(device)) { target, path ->
                assertTrue(target === device)
                assertEquals("/sdcard", path)
                val result = CompletableDeferred<List<DeviceFileEntry>>()
                pending.send(result)
                result.await()
            }
        }
        try {
            withTimeout(5_000) {
                val initial = pending.receive()
                withContext(Dispatchers.Main) { viewModel.onPageOpened() }
                assertTrue(pending.tryReceive().isFailure)

                val entry = DeviceFileEntry(
                    "sample.txt", "/sdcard/sample.txt", "-rw-r--r--", "1",
                    "2026-12-13", "01:00", FileListingService.TYPE_FILE
                )
                initial.complete(listOf(entry))
                viewModel.uiState.first { it.children == listOf(entry) }

                withContext(Dispatchers.Main) { viewModel.onPageOpened() }
                pending.receive().complete(emptyList())
                viewModel.uiState.first { it.children.isEmpty() }
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun interruptedListingStaysSilentButActualTimeoutReachesTheUser() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val firstInterrupted = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val finishSecond = CompletableDeferred<Unit>()
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(MutableStateFlow(fakeDevice())) { _, _ ->
                if (firstStarted.complete(Unit)) {
                    try {
                        awaitCancellation()
                    } catch (_: CancellationException) {
                        firstInterrupted.complete(Unit)
                        throw TimeoutException("Interrupted read")
                    }
                }
                secondStarted.complete(Unit)
                finishSecond.await()
                throw TimeoutException("Device did not respond")
            }
        }
        try {
            withTimeout(5_000) {
                firstStarted.await()
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.Refresh)
                }
                firstInterrupted.await()
                secondStarted.await()
                withContext(Dispatchers.Main) {
                    assertEquals("", viewModel.uiState.value.toast)
                }
                finishSecond.complete(Unit)
                val reported = viewModel.uiState.first { it.toast.isNotEmpty() }
                assertTrue(reported.toast.contains("Device did not respond"))
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    private fun fakeDevice(): IDevice = Proxy.newProxyInstance(
        IDevice::class.java.classLoader,
        arrayOf(IDevice::class.java)
    ) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.singleOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "file-view-model-test-device"
            else -> error("Unexpected device call: ${method.name}")
        }
    } as IDevice
}
