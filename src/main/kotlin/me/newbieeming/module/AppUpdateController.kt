package me.newbieeming.module

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.Config
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LAST_UPDATE_CHECK_MS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SKIPPED_UPDATE_VERSION
import java.nio.file.Files
import java.nio.file.Path

internal sealed interface UpdateDownloadPhase {
    data object Idle : UpdateDownloadPhase
    data object CheckingCache : UpdateDownloadPhase
    data class Downloading(val progress: UpdateDownloadProgress) : UpdateDownloadPhase
    data class Ready(
        val file: Path,
        val fromCache: Boolean,
        val verifiedSha256: String? = null
    ) : UpdateDownloadPhase
    data object Installing : UpdateDownloadPhase
    data class OpenedExternal(val file: Path) : UpdateDownloadPhase
    data class Error(val message: String) : UpdateDownloadPhase
}

internal data class AppUpdateUiState(
    val availableUpdate: UpdateInfo? = null,
    val skippedVersion: String = "",
    val dialogVisible: Boolean = false,
    val dialogShowSkipButton: Boolean = true,
    val checkingUpdate: Boolean = false,
    val lastCheckMessage: String? = null,
    val lastCheckError: String? = null,
    val phase: UpdateDownloadPhase = UpdateDownloadPhase.Idle
) {
    val hasActiveUpdate: Boolean
        get() = availableUpdate != null && availableUpdate.version != skippedVersion
    val isDownloading: Boolean
        get() = phase is UpdateDownloadPhase.Downloading
    val isReadyToInstall: Boolean
        get() = phase is UpdateDownloadPhase.Ready
    val isInstalling: Boolean
        get() = phase is UpdateDownloadPhase.Installing
    val downloadFraction: Float?
        get() = (phase as? UpdateDownloadPhase.Downloading)?.progress?.fraction
}

internal class AppUpdateManager(
    private val scope: CoroutineScope,
    private val checkForUpdates: suspend (String) -> UpdateCheckResult = { version ->
        AppUpdater.checkForUpdates(version)
    },
    private val findCachedDownload: suspend (UpdateInfo) -> Path? = { info ->
        AppUpdater.findVerifiedCachedDownload(info)
    },
    private val downloadUpdate: suspend (UpdateInfo, String, Boolean, (UpdateDownloadProgress) -> Unit) -> Path = { info, version, force, onProgress ->
        AppUpdater.downloadUpdate(info, version, force, onProgress)
    },
    private val installUpdate: suspend (Path, InstallKind, String?) -> InstallOutcome = { file, kind, expectedSha256 ->
        AppUpdater.installUpdate(file, kind, expectedSha256)
    },
    private val openDownloadedFileLocation: suspend (Path) -> Unit = { file ->
        AppUpdater.openDownloadedFileLocation(file)
    },
    private val fileExists: suspend (Path) -> Boolean = { path ->
        Files.isRegularFile(path)
    },
    private val computeSha256: suspend (Path) -> String? = { path ->
        runCatching { AppUpdater.computeSha256(path) }.getOrNull()
    },
    private val verifyBeforeInstall: suspend (Path, UpdateInfo, String?) -> String? = { file, info, expectedSha256 ->
        AppUpdater.verifyPackageIntegrity(
            file = file,
            expectedSize = info.asset?.size ?: 0L,
            expectedSha256 = expectedSha256 ?: info.sha256
        )
    },
    private val readSkippedVersion: () -> String = {
        PreferencesUtil.get(PREFERENCES_SKIPPED_UPDATE_VERSION, "")
    },
    private val writeSkippedVersion: (String) -> Unit = { version ->
        PreferencesUtil.set(PREFERENCES_SKIPPED_UPDATE_VERSION, version)
    },
    private val writeLastCheckMs: (Long) -> Unit = { timestampMs ->
        PreferencesUtil.set(PREFERENCES_LAST_UPDATE_CHECK_MS, timestampMs)
    },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val periodicIntervalMs: Long = DEFAULT_PERIODIC_INTERVAL_MS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        const val DEFAULT_PERIODIC_INTERVAL_MS = 12L * 3600L * 1000L
    }

    private val lock = Any()
    private val _state = MutableStateFlow(
        AppUpdateUiState(
            skippedVersion = runCatching { readSkippedVersion() }.getOrDefault("")
        )
    )
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var lifecycleStarted = false
    private var lifecycleJob: Job? = null
    private var manualCheckJob: Job? = null
    private var cacheJob: Job? = null
    private var downloadJob: Job? = null
    private var installJob: Job? = null
    private var checkSequence = 0L
    private var latestCommittedCheckSeq = 0L
    private var cacheGeneration = 0L
    private var downloadGeneration = 0L

    fun startLifecycleChecks(
        autoCheckEnabled: () -> Boolean,
        currentVersion: String = Config.buildVersion
    ) {
        val jobToStart: Job
        synchronized(lock) {
            if (lifecycleStarted) return
            lifecycleStarted = true
            jobToStart = scope.launch(start = CoroutineStart.LAZY) {
                if (autoCheckEnabled()) {
                    performBackgroundCheck(currentVersion)
                }
                while (isActive) {
                    delay(periodicIntervalMs)
                    if (!autoCheckEnabled()) continue
                    performBackgroundCheck(currentVersion)
                }
            }
            lifecycleJob = jobToStart
        }
        jobToStart.start()
    }

    private suspend fun performBackgroundCheck(currentVersion: String) {
        val myCheckSeq = synchronized(lock) {
            val cur = _state.value
            if (cur.isDownloading || cur.isInstalling) return
            ++checkSequence
        }

        val result = try {
            checkForUpdates(currentVersion)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }

        when (result) {
            is UpdateCheckResult.UpToDate, UpdateCheckResult.NoReleasesYet -> {
                writeLastCheckMs(clockMs())
                synchronized(lock) {
                    if (myCheckSeq < latestCommittedCheckSeq) return
                    val cur = _state.value
                    if (cur.isDownloading || cur.isInstalling) return
                    latestCommittedCheckSeq = myCheckSeq
                    cancelCacheCheckLocked()
                    _state.value = cur.copy(
                        availableUpdate = null,
                        dialogVisible = false,
                        phase = UpdateDownloadPhase.Idle
                    )
                }
            }
            is UpdateCheckResult.Error -> Unit
            is UpdateCheckResult.UpdateAvailable -> {
                writeLastCheckMs(clockMs())
                val info = result.info
                var cacheJobToStart: Job? = null
                synchronized(lock) {
                    if (myCheckSeq < latestCommittedCheckSeq) return
                    val cur = _state.value
                    if (cur.isDownloading || cur.isInstalling) return
                    latestCommittedCheckSeq = myCheckSeq
                    val skipped = cur.skippedVersion
                    val sameRelease = isSameUpdate(cur.availableUpdate, info)
                    if (sameRelease) {
                        _state.value = cur.copy(
                            availableUpdate = info
                        )
                    } else {
                        cancelCacheCheckLocked()
                        if (info.version == skipped) {
                            _state.value = cur.copy(
                                availableUpdate = info,
                                dialogVisible = false,
                                phase = UpdateDownloadPhase.Idle
                            )
                        } else {
                            val shouldCheckCache = info.asset != null
                            _state.value = cur.copy(
                                availableUpdate = info,
                                dialogVisible = true,
                                dialogShowSkipButton = true,
                                phase = if (shouldCheckCache) UpdateDownloadPhase.CheckingCache else UpdateDownloadPhase.Idle
                            )
                            if (shouldCheckCache) {
                                cacheJobToStart = prepareCacheCheckLocked(info)
                            }
                        }
                    }
                }
                cacheJobToStart?.start()
            }
        }
    }

    fun checkManually(
        currentVersion: String = Config.buildVersion,
        formatUpToDate: (String) -> String = { it },
        formatNoReleases: () -> String = { "" },
        formatAvailable: (String) -> String = { it },
        formatFailed: (String) -> String = { it }
    ): Job {
        val jobToStart: Job
        synchronized(lock) {
            val existing = manualCheckJob
            if (existing != null && existing.isActive) return existing
            val myCheckSeq = ++checkSequence
            _state.update {
                it.copy(
                    checkingUpdate = true,
                    lastCheckMessage = null,
                    lastCheckError = null
                )
            }
            jobToStart = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    when (val result = checkForUpdates(currentVersion)) {
                        is UpdateCheckResult.UpToDate -> {
                            writeLastCheckMs(clockMs())
                            synchronized(lock) {
                                val cur = _state.value
                                val clearStale = myCheckSeq >= latestCommittedCheckSeq &&
                                    !cur.isDownloading && !cur.isInstalling
                                if (clearStale) {
                                    latestCommittedCheckSeq = myCheckSeq
                                    cancelCacheCheckLocked()
                                }
                                _state.value = cur.copy(
                                    availableUpdate = if (clearStale) null else cur.availableUpdate,
                                    dialogVisible = if (clearStale) false else cur.dialogVisible,
                                    phase = if (clearStale) UpdateDownloadPhase.Idle else cur.phase,
                                    lastCheckMessage = formatUpToDate(result.currentVersion),
                                    lastCheckError = null
                                )
                            }
                        }
                        UpdateCheckResult.NoReleasesYet -> {
                            writeLastCheckMs(clockMs())
                            synchronized(lock) {
                                val cur = _state.value
                                val clearStale = myCheckSeq >= latestCommittedCheckSeq &&
                                    !cur.isDownloading && !cur.isInstalling
                                if (clearStale) {
                                    latestCommittedCheckSeq = myCheckSeq
                                    cancelCacheCheckLocked()
                                }
                                _state.value = cur.copy(
                                    availableUpdate = if (clearStale) null else cur.availableUpdate,
                                    dialogVisible = if (clearStale) false else cur.dialogVisible,
                                    phase = if (clearStale) UpdateDownloadPhase.Idle else cur.phase,
                                    lastCheckMessage = formatNoReleases(),
                                    lastCheckError = null
                                )
                            }
                        }
                        is UpdateCheckResult.UpdateAvailable -> {
                            writeLastCheckMs(clockMs())
                            val info = result.info
                            var cacheJobToStart: Job? = null
                            synchronized(lock) {
                                val cur = _state.value
                                if (myCheckSeq < latestCommittedCheckSeq) {
                                    _state.value = cur.copy(
                                        dialogVisible = cur.availableUpdate != null,
                                        dialogShowSkipButton = true,
                                        lastCheckMessage = formatAvailable(cur.availableUpdate?.version ?: info.version),
                                        lastCheckError = null
                                    )
                                } else {
                                    latestCommittedCheckSeq = myCheckSeq
                                    val sameRelease = isSameUpdate(cur.availableUpdate, info)
                                    if (cur.isInstalling) {
                                        _state.value = cur.copy(
                                            dialogVisible = true,
                                            dialogShowSkipButton = true,
                                            lastCheckMessage = formatAvailable(info.version),
                                            lastCheckError = null
                                        )
                                    } else {
                                        val preservePhase = sameRelease && (
                                            cur.phase is UpdateDownloadPhase.Downloading ||
                                                cur.phase is UpdateDownloadPhase.Ready ||
                                                cur.phase is UpdateDownloadPhase.OpenedExternal
                                            )
                                        val shouldCheckCache = !preservePhase && info.asset != null
                                        val nextPhase = when {
                                            preservePhase -> cur.phase
                                            shouldCheckCache -> UpdateDownloadPhase.CheckingCache
                                            else -> UpdateDownloadPhase.Idle
                                        }
                                        if (!preservePhase) {
                                            if (!sameRelease) {
                                                downloadGeneration++
                                                downloadJob?.cancel()
                                                downloadJob = null
                                            }
                                            cancelCacheCheckLocked()
                                        }
                                        _state.value = cur.copy(
                                            availableUpdate = info,
                                            dialogVisible = true,
                                            dialogShowSkipButton = true,
                                            lastCheckMessage = formatAvailable(info.version),
                                            lastCheckError = null,
                                            phase = nextPhase
                                        )
                                        if (shouldCheckCache) {
                                            cacheJobToStart = prepareCacheCheckLocked(info)
                                        }
                                    }
                                }
                            }
                            cacheJobToStart?.start()
                        }
                        is UpdateCheckResult.Error -> {
                            synchronized(lock) {
                                _state.update {
                                    it.copy(
                                        lastCheckMessage = null,
                                        lastCheckError = formatFailed(result.message)
                                    )
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    synchronized(lock) {
                        _state.update {
                            it.copy(
                                lastCheckMessage = null,
                                lastCheckError = formatFailed(e.message ?: e.javaClass.simpleName)
                            )
                        }
                    }
                } finally {
                    synchronized(lock) {
                        _state.update { it.copy(checkingUpdate = false) }
                        manualCheckJob = null
                    }
                }
            }
            manualCheckJob = jobToStart
        }
        jobToStart.start()
        return jobToStart
    }

    private fun cancelCacheCheckLocked() {
        cacheGeneration++
        cacheJob?.cancel()
        cacheJob = null
    }

    private fun prepareCacheCheckLocked(info: UpdateInfo): Job {
        cancelCacheCheckLocked()
        val myCacheGen = ++cacheGeneration
        val jobToStart = scope.launch(start = CoroutineStart.LAZY) {
            val cached = try {
                withContext(ioDispatcher) { findCachedDownload(info) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val verifiedHash = if (cached != null) {
                info.sha256 ?: withContext(ioDispatcher) { computeSha256(cached) }
            } else {
                null
            }
            synchronized(lock) {
                if (myCacheGen != cacheGeneration) return@synchronized
                val cur = _state.value
                if (isSameUpdate(cur.availableUpdate, info) && cur.phase == UpdateDownloadPhase.CheckingCache) {
                    _state.value = cur.copy(
                        phase = if (cached != null) {
                            UpdateDownloadPhase.Ready(cached, fromCache = true, verifiedSha256 = verifiedHash)
                        } else {
                            UpdateDownloadPhase.Idle
                        }
                    )
                }
                cacheJob = null
            }
        }
        jobToStart.invokeOnCompletion { cause ->
            if (cause != null) {
                synchronized(lock) {
                    if (myCacheGen == cacheGeneration) {
                        val cur = _state.value
                        if (cur.phase == UpdateDownloadPhase.CheckingCache) {
                            _state.value = cur.copy(phase = UpdateDownloadPhase.Idle)
                        }
                        cacheJob = null
                    }
                }
            }
        }
        cacheJob = jobToStart
        return jobToStart
    }

    fun openDialog(showSkipButton: Boolean = true) {
        synchronized(lock) {
            val cur = _state.value
            if (cur.availableUpdate == null) return
            _state.value = cur.copy(
                dialogVisible = true,
                dialogShowSkipButton = showSkipButton
            )
        }
    }

    fun dismissDialog() {
        synchronized(lock) {
            _state.update { it.copy(dialogVisible = false) }
        }
    }

    fun skipCurrentVersion() {
        val versionToSkip: String
        synchronized(lock) {
            val cur = _state.value
            if (cur.isInstalling) return
            val info = cur.availableUpdate ?: return
            versionToSkip = info.version
            downloadGeneration++
            downloadJob?.cancel()
            downloadJob = null
            cancelCacheCheckLocked()
            _state.value = cur.copy(
                skippedVersion = versionToSkip,
                dialogVisible = false,
                phase = UpdateDownloadPhase.Idle
            )
        }
        writeSkippedVersion(versionToSkip)
    }

    fun startDownload(
        currentVersion: String = Config.buildVersion,
        forceRedownload: Boolean = false,
        formatFailed: (String) -> String = { it }
    ): Job? {
        val info: UpdateInfo
        val previousReady: UpdateDownloadPhase.Ready?
        val clearSkipped: Boolean
        val myGen: Long
        val jobToStart: Job

        synchronized(lock) {
            val cur = _state.value
            if (cur.isDownloading || cur.isInstalling) return null
            info = cur.availableUpdate ?: return null
            val asset = info.asset ?: return null

            cancelCacheCheckLocked()

            previousReady = cur.phase as? UpdateDownloadPhase.Ready
            clearSkipped = cur.skippedVersion == info.version
            val nextSkipped = if (clearSkipped) "" else cur.skippedVersion
            myGen = ++downloadGeneration
            var terminalHandled = false

            _state.value = cur.copy(
                skippedVersion = nextSkipped,
                phase = UpdateDownloadPhase.Downloading(
                    UpdateDownloadProgress(0L, asset.size.coerceAtLeast(0L))
                )
            )

            jobToStart = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val file = downloadUpdate(info, currentVersion, forceRedownload) { progress ->
                        synchronized(lock) {
                            if (myGen == downloadGeneration) {
                                _state.update { it.copy(phase = UpdateDownloadPhase.Downloading(progress)) }
                            }
                        }
                    }
                    val verifiedHash = info.sha256 ?: withContext(ioDispatcher) { computeSha256(file) }
                    synchronized(lock) {
                        if (myGen == downloadGeneration) {
                            terminalHandled = true
                            _state.update {
                                it.copy(
                                    phase = UpdateDownloadPhase.Ready(
                                        file = file,
                                        fromCache = false,
                                        verifiedSha256 = verifiedHash
                                    )
                                )
                            }
                            downloadJob = null
                        }
                    }
                } catch (e: CancellationException) {
                    withContext(NonCancellable) {
                        val restoredPhase = if (previousReady != null) {
                            val stillExists = try {
                                withContext(ioDispatcher) { fileExists(previousReady.file) }
                            } catch (_: Exception) {
                                false
                            }
                            if (stillExists) previousReady else UpdateDownloadPhase.Idle
                        } else {
                            UpdateDownloadPhase.Idle
                        }
                        synchronized(lock) {
                            if (myGen == downloadGeneration && !terminalHandled) {
                                terminalHandled = true
                                _state.update { it.copy(phase = restoredPhase) }
                                downloadJob = null
                            }
                        }
                    }
                    throw e
                } catch (e: Exception) {
                    synchronized(lock) {
                        if (myGen == downloadGeneration && !terminalHandled) {
                            terminalHandled = true
                            _state.update {
                                it.copy(
                                    phase = UpdateDownloadPhase.Error(
                                        formatFailed(e.message ?: e.javaClass.simpleName)
                                    )
                                )
                            }
                            downloadJob = null
                        }
                    }
                }
            }
            // Register completion cleanup BEFORE start() so cancelling before the coroutine body runs
            // can never leave state stuck in Downloading.
            jobToStart.invokeOnCompletion { cause ->
                if (cause != null) {
                    synchronized(lock) {
                        if (myGen == downloadGeneration && !terminalHandled) {
                            terminalHandled = true
                            _state.update { it.copy(phase = previousReady ?: UpdateDownloadPhase.Idle) }
                            downloadJob = null
                        }
                    }
                }
            }
            downloadJob = jobToStart
        }

        if (clearSkipped) {
            writeSkippedVersion("")
        }
        jobToStart.start()
        return jobToStart
    }

    fun cancelDownload() {
        val jobToCancel = synchronized(lock) { downloadJob }
        jobToCancel?.cancel()
    }

    fun installReadyUpdate(
        formatFailed: (String) -> String = { it },
        onExitApplication: () -> Unit
    ): Job? {
        val jobToStart: Job
        synchronized(lock) {
            val cur = _state.value
            if (cur.isInstalling || cur.isDownloading || installJob?.isActive == true) return null
            val info = cur.availableUpdate ?: return null

            when (val phase = cur.phase) {
                is UpdateDownloadPhase.OpenedExternal -> {
                    val file = phase.file
                    jobToStart = scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            withContext(ioDispatcher) { openDownloadedFileLocation(file) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _state.update {
                                it.copy(
                                    dialogVisible = true,
                                    phase = UpdateDownloadPhase.Error(
                                        formatFailed(e.message ?: e.javaClass.simpleName)
                                    )
                                )
                            }
                        } finally {
                            synchronized(lock) { installJob = null }
                        }
                    }
                    installJob = jobToStart
                }
                is UpdateDownloadPhase.Ready -> {
                    val file = phase.file
                    val expectedSha256 = phase.verifiedSha256 ?: info.sha256
                    _state.value = cur.copy(phase = UpdateDownloadPhase.Installing)
                    jobToStart = scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            val confirmedSha256 = withContext(ioDispatcher) {
                                verifyBeforeInstall(file, info, expectedSha256)
                            }
                            when (
                                val outcome = withContext(ioDispatcher) {
                                    installUpdate(file, info.installKind, confirmedSha256)
                                }
                            ) {
                                InstallOutcome.Restarting, InstallOutcome.ExitToInstall -> {
                                    onExitApplication()
                                }
                                is InstallOutcome.OpenedExternal -> {
                                    _state.update {
                                        it.copy(phase = UpdateDownloadPhase.OpenedExternal(outcome.file))
                                    }
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _state.update {
                                it.copy(
                                    dialogVisible = true,
                                    phase = UpdateDownloadPhase.Error(
                                        formatFailed(e.message ?: e.javaClass.simpleName)
                                    )
                                )
                            }
                        } finally {
                            synchronized(lock) { installJob = null }
                        }
                    }
                    installJob = jobToStart
                }
                else -> return null
            }
        }
        jobToStart.start()
        return jobToStart
    }

    private fun isSameUpdate(a: UpdateInfo?, b: UpdateInfo?): Boolean {
        if (a == null || b == null) return false
        return a.tagName == b.tagName &&
            a.version == b.version &&
            a.asset?.name == b.asset?.name &&
            a.asset?.size == b.asset?.size &&
            a.sha256 == b.sha256
    }
}

internal object AppUpdateController {
    private val manager = AppUpdateManager(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    )

    val state: StateFlow<AppUpdateUiState>
        get() = manager.state

    fun startLifecycleChecks(
        autoCheckEnabled: () -> Boolean,
        currentVersion: String = Config.buildVersion
    ) = manager.startLifecycleChecks(autoCheckEnabled, currentVersion)

    fun checkManually(
        currentVersion: String = Config.buildVersion,
        formatUpToDate: (String) -> String = { it },
        formatNoReleases: () -> String = { "" },
        formatAvailable: (String) -> String = { it },
        formatFailed: (String) -> String = { it }
    ): Job = manager.checkManually(
        currentVersion = currentVersion,
        formatUpToDate = formatUpToDate,
        formatNoReleases = formatNoReleases,
        formatAvailable = formatAvailable,
        formatFailed = formatFailed
    )

    fun openDialog(showSkipButton: Boolean = true) = manager.openDialog(showSkipButton)

    fun dismissDialog() = manager.dismissDialog()

    fun skipCurrentVersion() = manager.skipCurrentVersion()

    fun startDownload(
        currentVersion: String = Config.buildVersion,
        forceRedownload: Boolean = false,
        formatFailed: (String) -> String = { it }
    ): Job? = manager.startDownload(currentVersion, forceRedownload, formatFailed)

    fun cancelDownload() = manager.cancelDownload()

    fun installReadyUpdate(
        formatFailed: (String) -> String = { it },
        onExitApplication: () -> Unit
    ): Job? = manager.installReadyUpdate(formatFailed, onExitApplication)
}
