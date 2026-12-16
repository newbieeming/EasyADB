package me.newbieeming.module

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdateControllerTest {

    private fun sampleInfo(
        version: String = "2.0.7",
        assetName: String = "EasyADB-$version.msi",
        assetSize: Long = 1000L,
        installKind: InstallKind = InstallKind.WindowsMsi
    ): UpdateInfo = UpdateInfo(
        version = version,
        tagName = version,
        title = version,
        releaseNotes = "### Added\n- New feature",
        htmlUrl = "https://github.com/newbieeming/EasyADB/releases/tag/$version",
        publishedAt = "2026-12-16 12:00",
        prerelease = false,
        asset = GitHubAsset(name = assetName, size = assetSize),
        sha256 = "a".repeat(64),
        installKind = installKind
    )

    @Test
    fun `startup check runs immediately without 12h throttle and pops dialog when not skipped`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val checkCount = AtomicInteger(0)
            val recordedCheckMs = AtomicReference<Long?>(null)
            val cachedPath = Path.of("C:/Temp/EasyADB-2.0.7.msi")
            val info = sampleInfo("2.0.7")

            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = {
                    checkCount.incrementAndGet()
                    UpdateCheckResult.UpdateAvailable(info)
                },
                findCachedDownload = { cachedPath },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = { recordedCheckMs.set(it) },
                clockMs = { 123_456L },
                periodicIntervalMs = 60_000L
            )

            manager.startLifecycleChecks(autoCheckEnabled = { true }, currentVersion = "2.0.6")
            // Idempotent second invocation must not trigger another startup check.
            manager.startLifecycleChecks(autoCheckEnabled = { true }, currentVersion = "2.0.6")

            val readyState = withTimeout(5_000L) {
                manager.state.first { it.phase is UpdateDownloadPhase.Ready }
            }
            assertEquals(1, checkCount.get())
            assertEquals(123_456L, recordedCheckMs.get())
            assertEquals("2.0.7", readyState.availableUpdate?.version)
            assertTrue(readyState.dialogVisible)
            assertTrue(readyState.dialogShowSkipButton)
            assertTrue(readyState.hasActiveUpdate)
            assertEquals(
                UpdateDownloadPhase.Ready(cachedPath, fromCache = true, verifiedSha256 = info.sha256),
                readyState.phase
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `startup check suppresses dialog and active update when version is skipped`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val info = sampleInfo("2.0.6")
            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { null },
                readSkippedVersion = { "2.0.6" },
                writeSkippedVersion = {},
                writeLastCheckMs = {},
                periodicIntervalMs = 60_000L
            )

            manager.startLifecycleChecks(autoCheckEnabled = { true }, currentVersion = "2.0.5")

            val state = withTimeout(5_000L) {
                manager.state.first { it.availableUpdate != null }
            }
            assertEquals("2.0.6", state.availableUpdate?.version)
            assertEquals("2.0.6", state.skippedVersion)
            assertFalse(state.dialogVisible)
            assertFalse(state.hasActiveUpdate)
            assertEquals(UpdateDownloadPhase.Idle, state.phase)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `newer release after skipped version immediately shows dialog and active update`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val info = sampleInfo("2.0.7")
            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { null },
                readSkippedVersion = { "2.0.6" },
                writeSkippedVersion = {},
                writeLastCheckMs = {},
                periodicIntervalMs = 60_000L
            )

            manager.startLifecycleChecks(autoCheckEnabled = { true }, currentVersion = "2.0.5")

            val state = withTimeout(5_000L) {
                manager.state.first { it.availableUpdate?.version == "2.0.7" && it.phase == UpdateDownloadPhase.Idle }
            }
            assertTrue(state.dialogVisible)
            assertTrue(state.hasActiveUpdate)
            assertEquals("2.0.6", state.skippedVersion)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `periodic check fires during runtime and discovers new release`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val calls = AtomicInteger(0)
            val info = sampleInfo("2.0.8")
            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = {
                    if (calls.incrementAndGet() == 1) {
                        UpdateCheckResult.UpToDate("2.0.6")
                    } else {
                        UpdateCheckResult.UpdateAvailable(info)
                    }
                },
                findCachedDownload = { null },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {},
                periodicIntervalMs = 40L
            )

            manager.startLifecycleChecks(autoCheckEnabled = { true }, currentVersion = "2.0.6")

            val discovered = withTimeout(5_000L) {
                manager.state.first { it.availableUpdate?.version == "2.0.8" && it.dialogVisible }
            }
            assertTrue(calls.get() >= 2)
            assertTrue(discovered.hasActiveUpdate)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `dismissDialog during active download keeps download running until Ready`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val info = sampleInfo("2.0.7")
            val started = CompletableDeferred<Unit>()
            val finishDownload = CompletableDeferred<Path>()
            val finalPath = Path.of("C:/Temp/EasyADB-2.0.7.msi")

            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { null },
                downloadUpdate = { _, _, _, onProgress ->
                    onProgress(UpdateDownloadProgress(500L, 1000L))
                    started.complete(Unit)
                    finishDownload.await()
                },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {}
            )

            manager.checkManually(currentVersion = "2.0.6").join()
            withTimeout(5_000L) {
                manager.state.first { it.phase == UpdateDownloadPhase.Idle && it.availableUpdate != null }
            }

            val downloadJob = manager.startDownload(currentVersion = "2.0.6")
            assertNotNull(downloadJob)
            withTimeout(5_000L) { started.await() }

            val midState = withTimeout(5_000L) {
                manager.state.first { it.downloadFraction == 0.5f }
            }
            assertTrue(midState.dialogVisible)
            assertTrue(midState.isDownloading)

            manager.dismissDialog()
            assertFalse(manager.state.value.dialogVisible)
            assertTrue(manager.state.value.isDownloading)

            finishDownload.complete(finalPath)
            downloadJob.join()

            val finalState = manager.state.value
            assertFalse(finalState.dialogVisible)
            assertTrue(finalState.isReadyToInstall)
            assertTrue(finalState.hasActiveUpdate)
            assertEquals(
                UpdateDownloadPhase.Ready(finalPath, fromCache = false, verifiedSha256 = info.sha256),
                finalState.phase
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `cancelDownload cancels active download cleanly and restores cached Ready on force redownload`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val info = sampleInfo("2.0.7")
            val cachedPath = Path.of("C:/Temp/EasyADB-2.0.7.msi")
            val downloadStarted = AtomicReference(CompletableDeferred<Unit>())
            val neverEnding = AtomicReference(CompletableDeferred<Path>())

            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { null },
                downloadUpdate = { _, _, _, _ ->
                    downloadStarted.get().complete(Unit)
                    neverEnding.get().await()
                },
                fileExists = { it == cachedPath },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {}
            )

            manager.checkManually(currentVersion = "2.0.6").join()
            withTimeout(5_000L) {
                manager.state.first { it.phase == UpdateDownloadPhase.Idle && it.availableUpdate != null }
            }

            // 1. Cancel normal download -> Idle
            val firstJob = manager.startDownload(currentVersion = "2.0.6")!!
            withTimeout(5_000L) { downloadStarted.get().await() }
            manager.cancelDownload()
            firstJob.join()
            assertEquals(UpdateDownloadPhase.Idle, manager.state.value.phase)
            assertFalse(manager.state.value.isDownloading)

            // 2. Force redownload from Ready -> cancel restores previous Ready if file still exists
            val cachedScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val forceStarted = CompletableDeferred<Unit>()
                val forceGate = CompletableDeferred<Path>()
                val cachedManager = AppUpdateManager(
                    scope = cachedScope,
                    checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                    findCachedDownload = { cachedPath },
                    downloadUpdate = { _, _, _, _ ->
                        forceStarted.complete(Unit)
                        forceGate.await()
                    },
                    fileExists = { it == cachedPath },
                    readSkippedVersion = { "" },
                    writeSkippedVersion = {},
                    writeLastCheckMs = {}
                )
                cachedManager.checkManually(currentVersion = "2.0.6").join()
                val expectedReady = UpdateDownloadPhase.Ready(cachedPath, fromCache = true, verifiedSha256 = info.sha256)
                withTimeout(5_000L) {
                    cachedManager.state.first { it.phase == expectedReady }
                }

                val redownloadJob = cachedManager.startDownload(currentVersion = "2.0.6", forceRedownload = true)!!
                withTimeout(5_000L) { forceStarted.await() }
                assertTrue(cachedManager.state.value.isDownloading)

                cachedManager.cancelDownload()
                redownloadJob.join()
                assertEquals(expectedReady, cachedManager.state.value.phase)
            } finally {
                cachedScope.cancel()
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `skipCurrentVersion hides dialog, clears active update, persists version, and cancels download`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val info = sampleInfo("2.0.7")
            val started = CompletableDeferred<Unit>()
            val persistedSkipped = AtomicReference("")

            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { null },
                downloadUpdate = { _, _, _, _ ->
                    started.complete(Unit)
                    CompletableDeferred<Path>().await()
                },
                readSkippedVersion = { persistedSkipped.get() },
                writeSkippedVersion = { persistedSkipped.set(it) },
                writeLastCheckMs = {}
            )

            manager.checkManually(currentVersion = "2.0.6").join()
            withTimeout(5_000L) {
                manager.state.first { it.phase == UpdateDownloadPhase.Idle && it.availableUpdate != null }
            }

            val job = manager.startDownload(currentVersion = "2.0.6")!!
            withTimeout(5_000L) { started.await() }

            manager.skipCurrentVersion()
            job.join()

            val state = manager.state.value
            assertFalse(state.dialogVisible)
            assertFalse(state.hasActiveUpdate)
            assertEquals("2.0.7", state.skippedVersion)
            assertEquals("2.0.7", persistedSkipped.get())
            assertEquals(UpdateDownloadPhase.Idle, state.phase)
            assertTrue(job.isCancelled)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `manual check on skipped version keeps skipped until startDownload clears it`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val info = sampleInfo("2.0.7")
            val persistedSkipped = AtomicReference("2.0.7")
            val finalPath = Path.of("C:/Temp/EasyADB-2.0.7.msi")

            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { null },
                downloadUpdate = { _, _, _, _ -> finalPath },
                readSkippedVersion = { persistedSkipped.get() },
                writeSkippedVersion = { persistedSkipped.set(it) },
                writeLastCheckMs = {}
            )

            manager.checkManually(
                currentVersion = "2.0.6",
                formatAvailable = { "Available $it" }
            ).join()
            withTimeout(5_000L) {
                manager.state.first { it.phase == UpdateDownloadPhase.Idle && it.availableUpdate != null }
            }

            assertTrue(manager.state.value.dialogVisible)
            assertEquals("Available 2.0.7", manager.state.value.lastCheckMessage)
            assertEquals("2.0.7", manager.state.value.skippedVersion)
            assertFalse(manager.state.value.hasActiveUpdate)

            val job = manager.startDownload(currentVersion = "2.0.6")!!
            job.join()

            assertEquals("", persistedSkipped.get())
            assertEquals("", manager.state.value.skippedVersion)
            assertTrue(manager.state.value.hasActiveUpdate)
            assertEquals(
                UpdateDownloadPhase.Ready(finalPath, fromCache = false, verifiedSha256 = info.sha256),
                manager.state.value.phase
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `installReadyUpdate triggers exit on success and reopens dialog with error on failure`(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val info = sampleInfo("2.0.7", installKind = InstallKind.WindowsMsi)
            val readyFile = Path.of("C:/Temp/EasyADB-2.0.7.msi")

            // Case 1: Successful install verifies integrity and triggers onExitApplication
            val exitCount = AtomicInteger(0)
            val installedKind = AtomicReference<InstallKind?>(null)
            val installedSha = AtomicReference<String?>(null)
            val okManager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { readyFile },
                verifyBeforeInstall = { _, _, expectedSha -> expectedSha },
                installUpdate = { _, kind, sha ->
                    installedKind.set(kind)
                    installedSha.set(sha)
                    InstallOutcome.Restarting
                },
                fileExists = { true },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {}
            )
            okManager.checkManually(currentVersion = "2.0.6").join()
            withTimeout(5_000L) {
                okManager.state.first { it.isReadyToInstall }
            }
            okManager.dismissDialog()

            okManager.installReadyUpdate(onExitApplication = { exitCount.incrementAndGet() })!!.join()
            assertEquals(1, exitCount.get())
            assertEquals(InstallKind.WindowsMsi, installedKind.get())
            assertEquals(info.sha256, installedSha.get())

            // Case 2: Install failure reopens dialog and surfaces error message
            val failManager = AppUpdateManager(
                scope = scope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { readyFile },
                verifyBeforeInstall = { _, _, expectedSha -> expectedSha },
                installUpdate = { _, _, _ -> throw IOException("elevation rejected") },
                fileExists = { true },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {}
            )
            failManager.checkManually(currentVersion = "2.0.6").join()
            withTimeout(5_000L) {
                failManager.state.first { it.isReadyToInstall }
            }
            failManager.dismissDialog()
            assertFalse(failManager.state.value.dialogVisible)

            failManager.installReadyUpdate(
                formatFailed = { "Install failed: $it" },
                onExitApplication = { error("Should not exit on install failure") }
            )!!.join()

            val failState = failManager.state.value
            assertTrue(failState.dialogVisible, "Dialog must reopen on install error triggered while closed")
            val err = assertIs<UpdateDownloadPhase.Error>(failState.phase)
            assertEquals("Install failed: elevation rejected", err.message)

            // Case 3: Tampered file on disk before install fails integrity check without invoking installer
            val tempDir = Files.createTempDirectory("easyadb-tamper-test")
            try {
                val payload = "original-msi-payload".toByteArray()
                val realFile = tempDir.resolve("EasyADB-2.0.7.msi")
                Files.write(realFile, payload)
                val validHash = AppUpdater.computeSha256(realFile)
                val realInfo = sampleInfo("2.0.7", assetSize = payload.size.toLong()).copy(sha256 = validHash)

                val installerCalled = AtomicInteger(0)
                val tamperManager = AppUpdateManager(
                    scope = scope,
                    checkForUpdates = { UpdateCheckResult.UpdateAvailable(realInfo) },
                    findCachedDownload = { realFile },
                    installUpdate = { _, _, _ ->
                        installerCalled.incrementAndGet()
                        InstallOutcome.Restarting
                    },
                    readSkippedVersion = { "" },
                    writeSkippedVersion = {},
                    writeLastCheckMs = {}
                )
                tamperManager.checkManually(currentVersion = "2.0.6").join()
                withTimeout(5_000L) {
                    tamperManager.state.first { it.isReadyToInstall }
                }
                tamperManager.dismissDialog()

                // Tamper with downloaded file after cache check passed
                Files.write(realFile, "tampered-msi-payload".toByteArray())

                tamperManager.installReadyUpdate(
                    formatFailed = { "ERR: $it" },
                    onExitApplication = { error("Should not exit when file is tampered") }
                )!!.join()

                assertEquals(0, installerCalled.get())
                assertTrue(tamperManager.state.value.dialogVisible)
                val tamperErr = assertIs<UpdateDownloadPhase.Error>(tamperManager.state.value.phase)
                assertTrue(tamperErr.message.contains("Checksum mismatch"))
            } finally {
                tempDir.toFile().deleteRecursively()
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `immediate cancelDownload before coroutine body starts never leaves state stuck in Downloading`() = runBlocking {
        val queue = ConcurrentLinkedQueue<Runnable>()
        val manualDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queue.add(block)
            }
        }
        val pausedScope = CoroutineScope(SupervisorJob() + manualDispatcher)
        try {
            val info = sampleInfo("2.0.7")
            val manager = AppUpdateManager(
                scope = pausedScope,
                checkForUpdates = { UpdateCheckResult.UpdateAvailable(info) },
                findCachedDownload = { null },
                downloadUpdate = { _, _, _, _ -> error("downloadUpdate should not run when cancelled immediately") },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {},
                ioDispatcher = manualDispatcher
            )

            val checkJob = manager.checkManually(currentVersion = "2.0.6")
            while (queue.isNotEmpty()) queue.poll()?.run()
            checkJob.join()
            // Drain cache check
            while (queue.isNotEmpty()) queue.poll()?.run()
            assertEquals(UpdateDownloadPhase.Idle, manager.state.value.phase)

            // Start download (enqueues coroutine on manualDispatcher without executing body yet)
            val downloadJob = manager.startDownload(currentVersion = "2.0.6")!!
            assertTrue(manager.state.value.isDownloading)

            // Cancel BEFORE manualDispatcher executes the download coroutine body
            manager.cancelDownload()
            while (queue.isNotEmpty()) queue.poll()?.run()
            downloadJob.join()

            assertEquals(UpdateDownloadPhase.Idle, manager.state.value.phase)
            assertFalse(manager.state.value.isDownloading)
        } finally {
            pausedScope.cancel()
        }
    }

    @Test
    fun `UpToDate clears stale recalled availableUpdate and Ready state`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val calls = AtomicInteger(0)
            val info = sampleInfo("2.0.7")
            val cachedPath = Path.of("C:/Temp/EasyADB-2.0.7.msi")
            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = {
                    if (calls.incrementAndGet() == 1) {
                        UpdateCheckResult.UpdateAvailable(info)
                    } else {
                        UpdateCheckResult.UpToDate("2.0.6")
                    }
                },
                findCachedDownload = { cachedPath },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {}
            )

            manager.checkManually(currentVersion = "2.0.6").join()
            withTimeout(5_000L) {
                manager.state.first { it.isReadyToInstall }
            }
            assertNotNull(manager.state.value.availableUpdate)

            manager.checkManually(currentVersion = "2.0.6", formatUpToDate = { "Up to date $it" }).join()
            val state = manager.state.value
            assertNull(state.availableUpdate)
            assertFalse(state.dialogVisible)
            assertFalse(state.hasActiveUpdate)
            assertEquals(UpdateDownloadPhase.Idle, state.phase)
            assertEquals("Up to date 2.0.6", state.lastCheckMessage)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `concurrent check does not overwrite newly skipped version or stall CheckingCache`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val infoA = sampleInfo("2.0.7")
            val infoB = sampleInfo("2.0.8")
            val bgEntered = CompletableDeferred<Unit>()
            val bgRelease = CompletableDeferred<Unit>()
            val calls = AtomicInteger(0)

            val manager = AppUpdateManager(
                scope = scope,
                checkForUpdates = {
                    if (calls.incrementAndGet() == 1) {
                        bgEntered.complete(Unit)
                        bgRelease.await()
                        UpdateCheckResult.UpdateAvailable(infoA)
                    } else {
                        UpdateCheckResult.UpdateAvailable(infoB)
                    }
                },
                findCachedDownload = { null },
                readSkippedVersion = { "" },
                writeSkippedVersion = {},
                writeLastCheckMs = {},
                periodicIntervalMs = 60_000L
            )

            // Start background check (seq 1) and hold it in-flight
            manager.startLifecycleChecks(autoCheckEnabled = { true }, currentVersion = "2.0.6")
            withTimeout(5_000L) { bgEntered.await() }

            // Run manual check (seq 2) returning 2.0.8, then skip 2.0.8
            manager.checkManually(currentVersion = "2.0.6").join()
            withTimeout(5_000L) {
                manager.state.first { it.availableUpdate?.version == "2.0.8" && it.phase == UpdateDownloadPhase.Idle }
            }
            manager.skipCurrentVersion()
            assertEquals("2.0.8", manager.state.value.skippedVersion)
            assertFalse(manager.state.value.hasActiveUpdate)

            // Release stale background check (seq 1) — it must neither overwrite skippedVersion nor stall CheckingCache
            bgRelease.complete(Unit)
            kotlinx.coroutines.delay(150L)

            val finalState = manager.state.value
            assertEquals("2.0.8", finalState.availableUpdate?.version)
            assertEquals("2.0.8", finalState.skippedVersion)
            assertFalse(finalState.hasActiveUpdate)
            assertEquals(UpdateDownloadPhase.Idle, finalState.phase)
        } finally {
            scope.cancel()
        }
    }
}
