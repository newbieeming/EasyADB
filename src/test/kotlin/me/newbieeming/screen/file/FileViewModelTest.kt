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
import me.newbieeming.ddmlib.DevicePrivilegeStatus
import me.newbieeming.ddmlib.FilePrivilegeMode
import me.newbieeming.ddmlib.SuFlavor
import java.io.IOException
import java.lang.reflect.Proxy
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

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
            withTimeout(5_000.milliseconds) {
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

                val dataDir = "/data/user/0/com.android.settings"
                withContext(Dispatchers.Main) { viewModel.openPath("$dataDir/", device, isDirectory = true) }
                viewModel.uiState.first { it.parentPath == dataDir && !it.isLoading }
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
            val isEventThread = withTimeout(5_000.milliseconds) {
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
            withTimeout(5_000.milliseconds) {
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
            withTimeout(5_000.milliseconds) {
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

    @Test
    fun permissionDeniedCanSwitchToSuAndBackToShell() = runBlocking<Unit> {
        val device = fakeDevice()
        val dataApp = DeviceFileEntry(
            "app", "/data/app", "drwxrwx--x", "4096",
            "2026-12-22", "12:00", FileListingService.TYPE_DIRECTORY
        )
        val probeStatus = DevicePrivilegeStatus(
            uid = 2000,
            isAdbRoot = false,
            debuggable = true,
            buildType = "userdebug",
            suPath = "/system/xbin/su",
            suFlavor = SuFlavor.AospZero
        )
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                listDirectory = { _, _ -> emptyList() },
                listDirectoryWithPrivilege = { _, path, suFlavor ->
                    if (path == "/data" && suFlavor == null) {
                        throw IOException("find: .: Permission denied")
                    }
                    if (path == "/data" && suFlavor == SuFlavor.AospZero) {
                        listOf(dataApp)
                    } else {
                        emptyList()
                    }
                },
                probePrivilege = { probeStatus }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.device === device && !it.isLoading }
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath("/data"))
                }
                val denied = viewModel.uiState.first { !it.isLoading && it.isPermissionDenied }
                assertEquals(FilePrivilegeMode.Shell, denied.privilegeMode)
                assertEquals(SuFlavor.AospZero, denied.privilegeStatus?.suFlavor)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Privilege.EnableSuMode)
                }
                val granted = viewModel.uiState.first {
                    !it.isLoading && it.privilegeMode == FilePrivilegeMode.Su && it.children == listOf(dataApp)
                }
                assertEquals(false, granted.isPermissionDenied)
                assertEquals(SuFlavor.AospZero, granted.activeSuFlavor)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Privilege.DisableSuMode)
                }
                val backToShell = viewModel.uiState.first {
                    !it.isLoading && it.privilegeMode == FilePrivilegeMode.Shell && it.isPermissionDenied
                }
                assertTrue(backToShell.children.isEmpty())
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun restartAdbRootWaitsForRootReconnectAndRefreshes() = runBlocking<Unit> {
        val shellDevice = fakeDevice(serial = "test-serial", online = true)
        val rootDevice = fakeDevice(serial = "test-serial", online = true)
        val selected = MutableStateFlow<IDevice?>(shellDevice)
        val dataEntry = DeviceFileEntry(
            "system", "/data/system", "drwxrwxr-x", "4096",
            "2026-12-22", "12:00", FileListingService.TYPE_DIRECTORY
        )
        val shellStatus = DevicePrivilegeStatus(2000, false, true, "userdebug", "/system/xbin/su", SuFlavor.AospZero)
        val rootStatus = DevicePrivilegeStatus(0, true, true, "userdebug", "/system/xbin/su", null)

        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = selected,
                listDirectory = { _, _ -> emptyList() },
                listDirectoryWithPrivilege = { target, path, _ ->
                    if (path == "/data" && target === shellDevice) {
                        throw IOException("find: .: Permission denied")
                    }
                    if (path == "/data" && target === rootDevice) listOf(dataEntry) else emptyList()
                },
                probePrivilege = { target -> if (target === rootDevice) rootStatus else shellStatus },
                restartAdbRoot = {
                    selected.value = rootDevice
                    false
                },
                rootPollIntervalMs = 10L,
                rootWaitAttempts = 10
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.device === shellDevice && !it.isLoading }
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath("/data"))
                }
                viewModel.uiState.first { !it.isLoading && it.isPermissionDenied }

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(dataEntry.absolutePath))
                    viewModel.onEvent(FileUiEvent.Privilege.RestartAdbRoot)
                }
                val upgraded = viewModel.uiState.first {
                    !it.isLoading && it.privilegeMode == FilePrivilegeMode.AdbRoot && it.children == listOf(dataEntry)
                }
                assertEquals(false, upgraded.isSwitchingPrivilege)
                assertEquals(false, upgraded.isPermissionDenied)
                assertTrue(upgraded.selectedFilePaths.isEmpty())
                assertNull(upgraded.selectionAnchorPath)
                assertNull(upgraded.focusedFilePath)
                assertFalse(upgraded.isSelectionMode)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun restrictedFavoriteEntersPrivilegePromptAndOpensDirectlyAfterSu() = runBlocking<Unit> {
        val device = fakeDevice()
        val favoriteDir = "/data/data/com.example/shared_prefs"
        val prefsEntry = DeviceFileEntry(
            "app.xml", "$favoriteDir/app.xml", "-rw-rw----", "128",
            "2026-12-25", "10:00", FileListingService.TYPE_FILE
        )
        val probeStatus = DevicePrivilegeStatus(2000, false, true, "userdebug", "/system/xbin/su", SuFlavor.AospZero)
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                readPathTypeWithPrivilege = { _, path, suFlavor ->
                    if (path == favoriteDir && suFlavor == null) DevicePathType.PermissionDenied
                    else if (path == favoriteDir && suFlavor == SuFlavor.AospZero) DevicePathType.Directory
                    else DevicePathType.Missing
                },
                listDirectory = { _, _ -> emptyList() },
                listDirectoryWithPrivilege = { _, path, suFlavor ->
                    if (path == favoriteDir && suFlavor == SuFlavor.AospZero) listOf(prefsEntry) else emptyList()
                },
                probePrivilege = { probeStatus }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.device === device && !it.isLoading }
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.NavigateToFavorite("$favoriteDir/"))
                }
                val denied = viewModel.uiState.first { !it.isLoading && it.isPermissionDenied }
                assertEquals(favoriteDir, denied.parentPath)
                assertTrue(denied.canGoBack)
                assertEquals("", denied.toast)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Privilege.EnableSuMode)
                }
                val opened = viewModel.uiState.first {
                    !it.isLoading && it.privilegeMode == FilePrivilegeMode.Su && it.children == listOf(prefsEntry)
                }
                assertEquals(favoriteDir, opened.parentPath)
                assertEquals(false, opened.isPermissionDenied)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun restrictedFavoriteFileResolvesParentAfterAdbRootReconnect() = runBlocking<Unit> {
        val shellDevice = fakeDevice(serial = "fav-root-serial", online = true)
        val rootDevice = fakeDevice(serial = "fav-root-serial", online = true)
        val selected = MutableStateFlow<IDevice?>(shellDevice)
        val favoriteParent = "/data/data/com.example/shared_prefs"
        val favoriteFile = "$favoriteParent/app.xml"
        val prefsEntry = DeviceFileEntry(
            "app.xml", favoriteFile, "-rw-rw----", "128",
            "2026-12-25", "10:00", FileListingService.TYPE_FILE
        )
        val shellStatus = DevicePrivilegeStatus(2000, false, true, "userdebug", "/system/xbin/su", SuFlavor.AospZero)
        val rootStatus = DevicePrivilegeStatus(0, true, true, "userdebug", "/system/xbin/su", null)

        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = selected,
                readPathTypeWithPrivilege = { target, path, _ ->
                    when {
                        path == favoriteFile && target === shellDevice -> DevicePathType.PermissionDenied
                        path == favoriteFile && target === rootDevice -> DevicePathType.File
                        else -> DevicePathType.Missing
                    }
                },
                listDirectory = { _, _ -> emptyList() },
                listDirectoryWithPrivilege = { target, path, _ ->
                    if (path == favoriteParent && target === rootDevice) listOf(prefsEntry) else emptyList()
                },
                probePrivilege = { target -> if (target === rootDevice) rootStatus else shellStatus },
                restartAdbRoot = {
                    selected.value = rootDevice
                    false
                },
                rootPollIntervalMs = 10L,
                rootWaitAttempts = 10
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.device === shellDevice && !it.isLoading }
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.NavigateToFavorite(favoriteFile))
                }
                val denied = viewModel.uiState.first { !it.isLoading && it.isPermissionDenied }
                assertEquals(favoriteFile, denied.parentPath)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Privilege.RestartAdbRoot)
                }
                val opened = viewModel.uiState.first {
                    !it.isLoading &&
                        it.privilegeMode == FilePrivilegeMode.AdbRoot &&
                        it.parentPath == favoriteParent &&
                        it.children == listOf(prefsEntry)
                }
                assertEquals(false, opened.isPermissionDenied)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun restrictedFavoriteWithThrownPermissionErrorEntersPrivilegePrompt() = runBlocking<Unit> {
        val device = fakeDevice()
        val favoriteDir = "/data/data/com.example/plugin"
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                readPathTypeWithPrivilege = { _, path, _ ->
                    if (path == favoriteDir) throw IOException("find: .: Permission denied")
                    DevicePathType.Missing
                },
                listDirectory = { _, _ -> emptyList() },
                probePrivilege = {
                    DevicePrivilegeStatus(2000, false, false, "user", "/system/bin/su", SuFlavor.DashC)
                }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.device === device && !it.isLoading }
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.NavigateToFavorite(favoriteDir))
                }
                val denied = viewModel.uiState.first { !it.isLoading && it.isPermissionDenied }
                assertEquals(favoriteDir, denied.parentPath)
                assertEquals(SuFlavor.DashC, denied.privilegeStatus?.suFlavor)
                assertEquals("", denied.toast)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun missingFavoriteShowsToastWithoutEnteringPermissionPrompt() = runBlocking<Unit> {
        val device = fakeDevice()
        val missingPath = "/sdcard/does-not-exist"
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                readPathTypeWithPrivilege = { _, _, _ -> DevicePathType.Missing },
                listDirectory = { _, _ -> emptyList() }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.device === device && !it.isLoading }
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.NavigateToFavorite(missingPath))
                }
                val updated = viewModel.uiState.first { !it.isLoading && it.toast.contains(missingPath) }
                assertEquals("/sdcard", updated.parentPath)
                assertEquals(false, updated.isPermissionDenied)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun setViewModePersistsPreferenceAndPreservesSelectionState() = runBlocking<Unit> {
        val device = fakeDevice()
        val entries = listOf(
            testEntry("alpha.txt", "/sdcard/alpha.txt", FileListingService.TYPE_FILE),
            testEntry("beta.txt", "/sdcard/beta.txt", FileListingService.TYPE_FILE)
        )
        val savedModes = mutableListOf<FileViewMode>()
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                readViewMode = { FileViewMode.List },
                saveViewMode = { savedModes += it },
                listDirectory = { _, _ -> entries }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.children == entries && !it.isLoading }
                assertEquals(FileViewMode.List, viewModel.uiState.value.viewMode)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(entries[0].absolutePath))
                    viewModel.onEvent(FileUiEvent.UI.ToggleItemSelection(entries[1].absolutePath))
                    viewModel.onEvent(FileUiEvent.UI.SetViewMode(FileViewMode.Grid))
                }
                val switched = viewModel.uiState.first { it.viewMode == FileViewMode.Grid }
                assertEquals(listOf(FileViewMode.Grid), savedModes)
                assertEquals(setOf(entries[0].absolutePath, entries[1].absolutePath), switched.selectedFilePaths)
                assertEquals(entries[1].absolutePath, switched.selectionAnchorPath)
                assertEquals(entries[1].absolutePath, switched.focusedFilePath)
                assertTrue(switched.isSelectionMode)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun selectionEventsSupportRangeFocusAndClearSelection() = runBlocking<Unit> {
        val device = fakeDevice()
        val entries = listOf(
            testEntry("a.txt", "/sdcard/a.txt", FileListingService.TYPE_FILE),
            testEntry("b.txt", "/sdcard/b.txt", FileListingService.TYPE_FILE),
            testEntry("c.txt", "/sdcard/c.txt", FileListingService.TYPE_FILE),
            testEntry("d.txt", "/sdcard/d.txt", FileListingService.TYPE_FILE)
        )
        // 模拟 UI 按倒序排序后的可见路径列表
        val sortedVisible = entries.reversed().map { it.absolutePath }
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                readViewMode = { FileViewMode.Grid },
                saveViewMode = {},
                listDirectory = { _, _ -> entries }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.children == entries && !it.isLoading }

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(sortedVisible[0]))
                }
                val single = viewModel.uiState.value
                assertEquals(setOf(sortedVisible[0]), single.selectedFilePaths)
                assertEquals(sortedVisible[0], single.selectionAnchorPath)
                assertEquals(sortedVisible[0], single.focusedFilePath)
                assertTrue(single.hasSelection)
                assertFalse(single.isSelectionMode)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectRange(sortedVisible[2], sortedVisible, additive = false))
                }
                val ranged = viewModel.uiState.value
                assertEquals(setOf(sortedVisible[0], sortedVisible[1], sortedVisible[2]), ranged.selectedFilePaths)
                assertEquals(sortedVisible[0], ranged.selectionAnchorPath)
                assertEquals(sortedVisible[2], ranged.focusedFilePath)
                assertTrue(ranged.isSelectionMode)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(
                        FileUiEvent.UI.MoveFocus(
                            targetPath = sortedVisible[3],
                            focusOnly = true,
                            visiblePaths = sortedVisible
                        )
                    )
                }
                val focusMoved = viewModel.uiState.value
                assertEquals(ranged.selectedFilePaths, focusMoved.selectedFilePaths)
                assertEquals(sortedVisible[3], focusMoved.focusedFilePath)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.ClearSelection)
                }
                val cleared = viewModel.uiState.value
                assertTrue(cleared.selectedFilePaths.isEmpty())
                assertNull(cleared.selectionAnchorPath)
                assertNull(cleared.focusedFilePath)
                assertFalse(cleared.isSelectionMode)
                assertFalse(cleared.hasSelection)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun filterAndRefreshReconcileSelectionAnchorAndFocus() = runBlocking<Unit> {
        val device = fakeDevice()
        val entryA = testEntry("alpha.log", "/sdcard/alpha.log", FileListingService.TYPE_FILE)
        val entryB = testEntry("beta.log", "/sdcard/beta.log", FileListingService.TYPE_FILE)
        val entryC = testEntry("gamma.txt", "/sdcard/gamma.txt", FileListingService.TYPE_FILE)
        var currentListing = listOf(entryA, entryB, entryC)
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                readViewMode = { FileViewMode.List },
                saveViewMode = {},
                listDirectory = { _, _ -> currentListing }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.children == currentListing && !it.isLoading }

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(entryA.absolutePath))
                    viewModel.onEvent(FileUiEvent.UI.ToggleItemSelection(entryC.absolutePath))
                    viewModel.onEvent(FileUiEvent.UI.UpdateFilter("gamma"))
                }
                val filtered = viewModel.uiState.first { it.children == listOf(entryC) }
                assertEquals(setOf(entryC.absolutePath), filtered.selectedFilePaths)
                assertEquals(entryC.absolutePath, filtered.selectionAnchorPath)
                assertEquals(entryC.absolutePath, filtered.focusedFilePath)

                // 刷新后目录移除了 gamma.txt，对账应清空残余选择、锚点与焦点
                currentListing = listOf(entryA, entryB)
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.Navigation.Refresh)
                }
                val refreshed = viewModel.uiState.first { !it.isLoading && it.children.isEmpty() }
                assertTrue(refreshed.selectedFilePaths.isEmpty())
                assertNull(refreshed.selectionAnchorPath)
                assertNull(refreshed.focusedFilePath)
                assertFalse(refreshed.isSelectionMode)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun navigationHistoryDeviceSwitchAndDisableSuClearSelectionState() = runBlocking<Unit> {
        val device1 = fakeDevice(serial = "device-1")
        val device2 = fakeDevice(serial = "device-2")
        val selected = MutableStateFlow<IDevice?>(device1)
        val rootEntry = testEntry("sub", "/sdcard/sub", FileListingService.TYPE_DIRECTORY)
        val subEntry = testEntry("item.txt", "/sdcard/sub/item.txt", FileListingService.TYPE_FILE)
        val probeStatus = DevicePrivilegeStatus(2000, false, true, "userdebug", "/system/xbin/su", SuFlavor.AospZero)
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = selected,
                readViewMode = { FileViewMode.List },
                saveViewMode = {},
                listDirectory = { _, _ -> emptyList() },
                listDirectoryWithPrivilege = { _, path, _ ->
                    if (path == "/sdcard/sub") listOf(subEntry) else listOf(rootEntry)
                },
                probePrivilege = { probeStatus }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.children == listOf(rootEntry) && !it.isLoading }

                // 进入子目录清空选择
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(rootEntry.absolutePath))
                    viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath("/sdcard/sub"))
                }
                val inSub = viewModel.uiState.first { it.parentPath == "/sdcard/sub" && !it.isLoading }
                assertTrue(inSub.selectedFilePaths.isEmpty())
                assertNull(inSub.selectionAnchorPath)
                assertNull(inSub.focusedFilePath)

                // 后退与前进均清空选择
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(subEntry.absolutePath))
                    viewModel.onEvent(FileUiEvent.Navigation.GoBack)
                }
                val wentBack = viewModel.uiState.first { it.parentPath == "/sdcard" && !it.isLoading }
                assertTrue(wentBack.selectedFilePaths.isEmpty())
                assertNull(wentBack.selectionAnchorPath)
                assertNull(wentBack.focusedFilePath)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(rootEntry.absolutePath))
                    viewModel.onEvent(FileUiEvent.Navigation.GoForward)
                }
                val wentForward = viewModel.uiState.first { it.parentPath == "/sdcard/sub" && !it.isLoading }
                assertTrue(wentForward.selectedFilePaths.isEmpty())
                assertNull(wentForward.selectionAnchorPath)
                assertNull(wentForward.focusedFilePath)

                // 进入 su 模式清空选择、锚点与焦点
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(subEntry.absolutePath))
                    viewModel.onEvent(FileUiEvent.Privilege.EnableSuMode)
                }
                val enabledSu = viewModel.uiState.first { it.privilegeMode == FilePrivilegeMode.Su && !it.isLoading }
                assertTrue(enabledSu.selectedFilePaths.isEmpty())
                assertNull(enabledSu.selectionAnchorPath)
                assertNull(enabledSu.focusedFilePath)
                assertFalse(enabledSu.isSelectionMode)

                // 退出 su 模式清空选择、锚点与焦点
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(subEntry.absolutePath))
                    viewModel.onEvent(FileUiEvent.Privilege.DisableSuMode)
                }
                val disabledSu = viewModel.uiState.first { it.privilegeMode == FilePrivilegeMode.Shell && !it.isLoading }
                assertTrue(disabledSu.selectedFilePaths.isEmpty())
                assertNull(disabledSu.selectionAnchorPath)
                assertNull(disabledSu.focusedFilePath)

                // 切换设备清空选择、锚点与焦点
                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.SelectSingle(subEntry.absolutePath))
                    selected.value = device2
                }
                val switchedDevice = viewModel.uiState.first { it.device === device2 && !it.isLoading }
                assertTrue(switchedDevice.selectedFilePaths.isEmpty())
                assertNull(switchedDevice.selectionAnchorPath)
                assertNull(switchedDevice.focusedFilePath)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    @Test
    fun downloadFilesCallsDirectoryPickerDirectlyAndShowsFolderSpecificToast() = runBlocking<Unit> {
        val device = fakeDevice()
        val fileEntry = testEntry("report.txt", "/sdcard/report.txt", FileListingService.TYPE_FILE)
        val folderEntry = testEntry("DCIM", "/sdcard/DCIM", FileListingService.TYPE_DIRECTORY)
        val pickedTitles = mutableListOf<String>()
        val enqueued = mutableListOf<Pair<List<DeviceFileEntry>, SuFlavor?>>()
        val probeStatus = DevicePrivilegeStatus(2000, false, true, "userdebug", "/system/xbin/su", SuFlavor.AospZero)
        val viewModel = withContext(Dispatchers.Main) {
            FileViewModel(
                selectedDevice = MutableStateFlow(device),
                readViewMode = { FileViewMode.List },
                saveViewMode = {},
                pickDownloadDirectory = { title ->
                    pickedTitles += title
                    "/tmp/easyadb-download"
                },
                enqueueDownload = { _, files, _, suFlavor ->
                    enqueued += files to suFlavor
                },
                listDirectory = { _, _ -> listOf(fileEntry, folderEntry) },
                listDirectoryWithPrivilege = { _, _, _ -> listOf(fileEntry, folderEntry) },
                probePrivilege = { probeStatus }
            )
        }
        try {
            withTimeout(5_000.milliseconds) {
                viewModel.uiState.first { it.children.size == 2 && !it.isLoading }

                withContext(Dispatchers.Main) {
                    viewModel.onFileOperation(
                        FileUiEvent.FileOperation.DownloadFiles(listOf(fileEntry)),
                        viewModel.uiState.value
                    )
                }
                val fileToast = viewModel.uiState.first { it.toast.isNotEmpty() }.toast
                assertEquals(viewModel.getString("tasks.added"), fileToast)
                assertEquals(1, pickedTitles.size)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.Toast(""))
                    viewModel.onFileOperation(
                        FileUiEvent.FileOperation.DownloadFiles(listOf(fileEntry, folderEntry)),
                        viewModel.uiState.value
                    )
                }
                val folderToast = viewModel.uiState.first { it.toast.isNotEmpty() }.toast
                assertEquals(viewModel.getString("tasks.added.withFolders"), folderToast)
                assertEquals(2, pickedTitles.size)

                withContext(Dispatchers.Main) {
                    viewModel.onEvent(FileUiEvent.UI.Toast(""))
                    viewModel.onEvent(FileUiEvent.Privilege.EnableSuMode)
                }
                viewModel.uiState.first { it.privilegeMode == FilePrivilegeMode.Su && !it.isLoading }

                withContext(Dispatchers.Main) {
                    viewModel.onFileOperation(
                        FileUiEvent.FileOperation.DownloadFiles(listOf(folderEntry)),
                        viewModel.uiState.value
                    )
                }
                val folderSuToast = viewModel.uiState.first { it.toast.isNotEmpty() }.toast
                assertEquals(viewModel.getString("tasks.added.withFoldersSu"), folderSuToast)
                assertTrue(folderSuToast.contains("/data/local/tmp"))
                assertEquals(3, enqueued.size)
                assertEquals(SuFlavor.AospZero, enqueued.last().second)
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    private fun testEntry(name: String, path: String, type: Int): DeviceFileEntry = DeviceFileEntry(
        name = name,
        absolutePath = path,
        permissions = if (type == FileListingService.TYPE_DIRECTORY) "drwxr-xr-x" else "-rw-r--r--",
        size = "128",
        date = "2026-12-30",
        time = "10:00",
        type = type
    )

    private fun fakeDevice(serial: String = "file-view-model-test-device", online: Boolean = true): IDevice =
        Proxy.newProxyInstance(
            IDevice::class.java.classLoader,
            arrayOf(IDevice::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "getSerialNumber" -> serial
                "isOnline" -> online
                "equals" -> proxy === args?.singleOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> serial
                else -> error("Unexpected device call: ${method.name}")
            }
        } as IDevice
}
