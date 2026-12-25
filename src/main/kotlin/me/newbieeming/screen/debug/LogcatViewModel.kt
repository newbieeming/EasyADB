package me.newbieeming.screen.debug

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.defaultScreenshotSavePath
import me.newbieeming.util.NativeFileDialog
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_AUTO_SCROLL
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_FIND_MATCH_CASE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_FIND_REGEX
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_FIND_WHOLE_WORD
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_MIN_LEVEL
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_OUTPUT_DIR
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_QUERY
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_RECORD_WITH_LOG
import me.newbieeming.util.ScreenshotHelper
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal data class LogcatUiState(
    val device: IDevice? = null,
    val entries: List<LogcatEntry> = emptyList(),
    val pidToPackage: Map<String, String> = emptyMap(),
    val minLevel: LogLevel = LogLevel.Verbose,
    val query: String = "",
    val paused: Boolean = false,
    val autoScroll: Boolean = true,
    val capturingLog: Boolean = false,
    val captureLogPath: String? = null,
    val recording: Boolean = false,
    val recordingSeconds: Int = 0,
    val recordWithLog: Boolean = true,
    val outputDir: String = defaultScreenshotSavePath,
    val findMatchCase: Boolean = false,
    val findWholeWord: Boolean = false,
    val findRegex: Boolean = false,
    val message: String? = null
)

internal fun loadInitialLogcatState(): LogcatUiState {
    val levelName = PreferencesUtil.get(PREFERENCES_LOGCAT_MIN_LEVEL, LogLevel.Verbose.name)
    val minLevel = LogLevel.entries.firstOrNull { it.name == levelName } ?: LogLevel.Verbose
    val outputDir = PreferencesUtil.get(PREFERENCES_LOGCAT_OUTPUT_DIR, "").ifBlank { defaultScreenshotSavePath }
    return LogcatUiState(
        minLevel = minLevel,
        query = PreferencesUtil.get(PREFERENCES_LOGCAT_QUERY, ""),
        autoScroll = PreferencesUtil.get(PREFERENCES_LOGCAT_AUTO_SCROLL, true),
        recordWithLog = PreferencesUtil.get(PREFERENCES_LOGCAT_RECORD_WITH_LOG, true),
        outputDir = outputDir,
        findMatchCase = PreferencesUtil.get(PREFERENCES_LOGCAT_FIND_MATCH_CASE, false),
        findWholeWord = PreferencesUtil.get(PREFERENCES_LOGCAT_FIND_WHOLE_WORD, false),
        findRegex = PreferencesUtil.get(PREFERENCES_LOGCAT_FIND_REGEX, false)
    )
}

private const val MAX_LOG_LINES = 2500
private const val UI_PUBLISH_INTERVAL_MS = 150L
private val FILE_TS_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
private val LOGCAT_WHITESPACE_REGEX = Regex("\\s+")

internal class LogcatRingBuffer(private val capacity: Int = MAX_LOG_LINES) {
    private val lock = Any()
    private val deque = ArrayDeque<LogcatEntry>(capacity)
    private val deferredRaw = ArrayDeque<String>(capacity)
    private var version = 0L
    private var publishedVersion = 0L

    fun append(entry: LogcatEntry, parser: ((String) -> LogcatEntry)? = null) = synchronized(lock) {
        if (deferredRaw.isNotEmpty() && parser != null) drainDeferredLocked(parser)
        if (deque.size >= capacity) deque.removeFirst()
        deque.addLast(entry)
        version++
    }

    fun appendDeferredRaw(line: String) = synchronized(lock) {
        if (deferredRaw.size >= capacity) deferredRaw.removeFirst()
        deferredRaw.addLast(line)
        version++
    }

    fun lastRaw(): String? = synchronized(lock) {
        deferredRaw.lastOrNull() ?: deque.lastOrNull()?.raw
    }

    fun clear() = synchronized(lock) {
        deque.clear()
        deferredRaw.clear()
        version++
        publishedVersion = version
    }

    fun snapshotIfDirty(parser: (String) -> LogcatEntry): List<LogcatEntry>? = synchronized(lock) {
        if (version == publishedVersion) return null
        if (deferredRaw.isNotEmpty()) drainDeferredLocked(parser)
        publishedVersion = version
        ArrayList(deque)
    }

    private fun drainDeferredLocked(parser: (String) -> LogcatEntry) {
        while (deferredRaw.isNotEmpty()) {
            if (deque.size >= capacity) deque.removeFirst()
            deque.addLast(parser(deferredRaw.removeFirst()))
        }
    }
}

internal class LogcatViewModel : BaseViewModel<LogcatUiState>() {
    override val _uiState = MutableStateFlow(loadInitialLogcatState())

    private var streamJob: Job? = null
    private var psJob: Job? = null
    private var uiPublishJob: Job? = null
    private var recordJob: Job? = null
    private var timerJob: Job? = null
    private var activeRecordProcess: Process? = null
    private var activeRemotePath: String? = null
    private var activeLocalVideoPath: String? = null
    private var activePairedLogCapture = false
    @Volatile
    private var visibleInUi = false
    private val nextId = java.util.concurrent.atomic.AtomicLong(1L)
    private val lineParser: (String) -> LogcatEntry = { parseLogcatLine(nextId.getAndIncrement(), it) }

    private val logBuffer = LogcatRingBuffer(MAX_LOG_LINES)
    private val bufferSyncLock = Any()
    private val processLock = Any()
    private var activeLogcatProcess: Process? = null
    private val captureLock = Any()
    private var logWriter: BufferedWriter? = null

    init {
        viewModelScope.launch {
            DeviceManager.device.collectLatest { device ->
                stopCaptureInternal()
                stopRecordingInternal(discard = true)
                stopStreamJobs()
                synchronized(bufferSyncLock) {
                    logBuffer.clear()
                    _uiState.update { it.copy(device = device, entries = emptyList(), pidToPackage = emptyMap()) }
                }
                syncBackgroundWork()
            }
        }
    }

    fun setVisible(visible: Boolean) {
        if (visibleInUi == visible) return
        visibleInUi = visible
        syncBackgroundWork()
    }

    private fun syncBackgroundWork(preserveEntries: Boolean = false) {
        val state = _uiState.value
        val device = state.device
        val shouldStream = device != null && ((visibleInUi && !state.paused) || state.capturingLog)
        val shouldPollPs = device != null && visibleInUi
        val shouldPublishUi = device != null && visibleInUi && !state.paused

        if (shouldStream) {
            if (streamJob?.isActive != true) {
                val keepEntries = preserveEntries || state.paused || (!visibleInUi && state.capturingLog)
                val tailLines = if (keepEntries) 1 else MAX_LOG_LINES
                val dedupeRaw = if (keepEntries) logBuffer.lastRaw() else null
                if (!keepEntries) {
                    synchronized(bufferSyncLock) {
                        logBuffer.clear()
                        _uiState.update { it.copy(entries = emptyList()) }
                    }
                }
                streamJob = viewModelScope.launch(Dispatchers.IO) { streamLogcat(device, tailLines, dedupeRaw) }
            }
        } else {
            stopStreamJob()
        }

        if (shouldPollPs) {
            if (psJob?.isActive != true) {
                psJob = viewModelScope.launch(Dispatchers.IO) { pollProcesses(device) }
            }
        } else {
            psJob?.cancel()
            psJob = null
        }

        if (shouldPublishUi) {
            if (uiPublishJob?.isActive != true) {
                uiPublishJob = viewModelScope.launch(Dispatchers.Default) { publishUiSnapshots(device) }
            }
        } else {
            uiPublishJob?.cancel()
            uiPublishJob = null
        }
    }

    private fun stopStreamJob() {
        streamJob?.cancel()
        streamJob = null
        val proc = synchronized(processLock) {
            activeLogcatProcess.also { activeLogcatProcess = null }
        }
        if (proc != null && proc.isAlive) {
            runCatching { proc.destroyForcibly() }
        }
    }

    private fun stopStreamJobs() {
        stopStreamJob()
        psJob?.cancel()
        psJob = null
        uiPublishJob?.cancel()
        uiPublishJob = null
    }

    private fun publishSnapshotIfActive(device: IDevice) {
        synchronized(bufferSyncLock) {
            if (_uiState.value.device !== device || !visibleInUi || _uiState.value.paused) return
            val snapshot = logBuffer.snapshotIfDirty(lineParser) ?: return
            _uiState.update { if (it.device === device) it.copy(entries = snapshot) else it }
        }
    }

    private suspend fun publishUiSnapshots(device: IDevice) {
        publishSnapshotIfActive(device)
        while (currentCoroutineContextIsActive()) {
            delay(UI_PUBLISH_INTERVAL_MS)
            publishSnapshotIfActive(device)
        }
    }

    private suspend fun pollProcesses(device: IDevice) {
        while (currentCoroutineContextIsActive()) {
            val map = runCatching { fetchPidToPackage(device) }.getOrDefault(emptyMap())
            if (map.isNotEmpty()) {
                _uiState.update { it.copy(pidToPackage = map) }
            }
            delay(5000)
        }
    }

    private suspend fun fetchPidToPackage(device: IDevice): Map<String, String> {
        val output = runCatching { DeviceOperate.queryShell("ps -A -o PID,NAME", device) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && !it.contains("bad -o", ignoreCase = true) }
            ?: DeviceOperate.queryShell("ps", device)
        val result = LinkedHashMap<String, String>()
        output.lineSequence().drop(1).forEach { line ->
            val parts = line.trim().split(LOGCAT_WHITESPACE_REGEX)
            if (parts.size >= 2) {
                val pid = parts.firstOrNull { it.all(Char::isDigit) } ?: return@forEach
                val name = parts.last()
                if (name.isNotBlank() && !name.startsWith("[")) {
                    result[pid] = name
                }
            }
        }
        return result
    }

    private suspend fun streamLogcat(device: IDevice, tailLines: Int, dedupeFirstRaw: String?) {
        val executable = DeviceManager.adbExecutablePath.value ?: return
        val baseCmd = listOf(executable, "-s", device.serialNumber, "logcat", "-v", "threadtime")
        val cmd = if (tailLines > 0) baseCmd + listOf("-T", tailLines.toString()) else baseCmd
        if (!runLogcatCommand(device, cmd, dedupeFirstRaw) && tailLines > 0 && currentCoroutineContextIsActive()) {
            runLogcatCommand(device, baseCmd, dedupeFirstRaw = null)
        }
    }

    private suspend fun runLogcatCommand(device: IDevice, command: List<String>, dedupeFirstRaw: String?): Boolean {
        val currentJob = kotlinx.coroutines.currentCoroutineContext()[Job]
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        var staleProcess: Process? = null
        val registered = synchronized(processLock) {
            if (currentJob?.isActive != true) {
                false
            } else {
                staleProcess = activeLogcatProcess
                activeLogcatProcess = process
                true
            }
        }
        staleProcess?.let { stale ->
            if (stale.isAlive) runCatching { stale.destroyForcibly() }
        }
        if (!registered) {
            runCatching { process.destroyForcibly() }
            return true
        }
        var receivedStructuredLog = false
        var pendingDedupe = dedupeFirstRaw
        try {
            process.outputStream.close()
            val reader = process.inputStream.bufferedReader()
            while (currentCoroutineContextIsActive()) {
                val line = runInterruptible(Dispatchers.IO) { reader.readLine() } ?: break
                writeCapturedLine(line)
                if (!_uiState.value.paused) {
                    if (pendingDedupe != null && !line.startsWith("--------- beginning of ")) {
                        val isDup = line == pendingDedupe
                        pendingDedupe = null
                        if (isDup) {
                            receivedStructuredLog = true
                            continue
                        }
                    }
                    if (visibleInUi) {
                        val entry = lineParser(line)
                        if (entry.pid.isNotEmpty()) receivedStructuredLog = true
                        logBuffer.append(entry, lineParser)
                    } else {
                        if (line.length > 18 && line[2] == '-' && line[5] == ' ') receivedStructuredLog = true
                        logBuffer.appendDeferredRaw(line)
                    }
                }
            }
            publishSnapshotIfActive(device)
            val exitCode = if (currentCoroutineContextIsActive()) {
                runInterruptible(Dispatchers.IO) {
                    if (process.waitFor(1, TimeUnit.SECONDS)) process.exitValue() else 0
                }
            } else 0
            return exitCode == 0 || receivedStructuredLog
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return true
        } finally {
            synchronized(processLock) {
                if (activeLogcatProcess === process) activeLogcatProcess = null
            }
            if (process.isAlive) runCatching { process.destroyForcibly() }
        }
    }

    private fun writeCapturedLine(line: String) {
        synchronized(captureLock) {
            logWriter?.let { writer ->
                runCatching {
                    writer.write(line)
                    writer.newLine()
                }
            }
        }
    }

    fun setQuery(query: String) {
        PreferencesUtil.set(PREFERENCES_LOGCAT_QUERY, query)
        _uiState.update { it.copy(query = query) }
    }

    fun setLevel(level: LogLevel) {
        PreferencesUtil.set(PREFERENCES_LOGCAT_MIN_LEVEL, level.name)
        _uiState.update { it.copy(minLevel = level) }
    }

    fun togglePause() {
        _uiState.update { it.copy(paused = !it.paused) }
        syncBackgroundWork(preserveEntries = true)
    }

    fun toggleAutoScroll() {
        val next = _uiState.updateAndGet { it.copy(autoScroll = !it.autoScroll) }.autoScroll
        PreferencesUtil.set(PREFERENCES_LOGCAT_AUTO_SCROLL, next)
    }

    fun toggleRecordWithLog() {
        val next = _uiState.updateAndGet { it.copy(recordWithLog = !it.recordWithLog) }.recordWithLog
        PreferencesUtil.set(PREFERENCES_LOGCAT_RECORD_WITH_LOG, next)
    }

    fun toggleFindMatchCase() {
        val next = _uiState.updateAndGet { it.copy(findMatchCase = !it.findMatchCase) }.findMatchCase
        PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_MATCH_CASE, next)
    }

    fun toggleFindWholeWord() {
        val next = _uiState.updateAndGet { it.copy(findWholeWord = !it.findWholeWord) }.findWholeWord
        PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_WHOLE_WORD, next)
    }

    fun toggleFindRegex() {
        val next = _uiState.updateAndGet { it.copy(findRegex = !it.findRegex) }.findRegex
        PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_REGEX, next)
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun clearLogs() {
        val device = _uiState.value.device ?: return
        synchronized(bufferSyncLock) {
            logBuffer.clear()
            _uiState.update { it.copy(entries = emptyList()) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { DeviceOperate.shell("logcat -c", device) }
        }
    }

    fun takeScreenshot() {
        val device = _uiState.value.device ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val savedPath = ScreenshotHelper.capture(device) ?: return@launch
            val msg = if (savedPath.isNotBlank()) {
                getString("logcat.record.saved", savedPath)
            } else {
                getString("logcat.screenshot.done")
            }
            _uiState.update { it.copy(message = msg) }
        }
    }

    fun pickOutputDir() {
        viewModelScope.launch {
            val initialDirectory = _uiState.value.outputDir
                .takeIf(String::isNotBlank)
                ?.let(::File)
            val dir = NativeFileDialog.pickDirectory(
                title = getString("logcat.outputDir"),
                initialDirectory = initialDirectory
            ) ?: return@launch
            PreferencesUtil.set(PREFERENCES_LOGCAT_OUTPUT_DIR, dir.absolutePath)
            _uiState.update { it.copy(outputDir = dir.absolutePath) }
        }
    }

    fun exportFilteredLogs(filtered: List<LogcatEntry>) {
        viewModelScope.launch {
            val initialDirectory = _uiState.value.outputDir
                .takeIf(String::isNotBlank)
                ?.let(::File)
            val file = NativeFileDialog.saveFile(
                title = getString("logcat.export"),
                suggestedName = "logcat_${LocalDateTime.now().format(FILE_TS_FORMAT)}",
                extension = "log",
                initialDirectory = initialDirectory
            ) ?: return@launch
            withContext(Dispatchers.IO) {
                file.writeText(filtered.joinToString("\n") { it.raw })
            }
            _uiState.update { it.copy(message = getString("logcat.record.saved", file.absolutePath)) }
        }
    }

    fun toggleLogCapture() {
        if (_uiState.value.capturingLog) {
            val savedPath = stopCaptureInternal()
            if (savedPath != null) {
                _uiState.update { it.copy(message = getString("logcat.record.saved", savedPath)) }
            }
        } else {
            val ts = LocalDateTime.now().format(FILE_TS_FORMAT)
            startCaptureInternal("logcat_$ts.log")
        }
    }

    private fun startCaptureInternal(fileName: String): String? {
        val dir = File(_uiState.value.outputDir).apply { mkdirs() }
        val file = File(dir, fileName)
        return runCatching {
            synchronized(captureLock) {
                logWriter?.close()
                logWriter = BufferedWriter(FileWriter(file, true))
            }
            _uiState.update { it.copy(capturingLog = true, captureLogPath = file.absolutePath) }
            syncBackgroundWork(preserveEntries = true)
            file.absolutePath
        }.onFailure { e ->
            _uiState.update { it.copy(message = e.message ?: e.javaClass.simpleName) }
        }.getOrNull()
    }

    private fun stopCaptureInternal(): String? {
        val path = _uiState.value.captureLogPath
        synchronized(captureLock) {
            runCatching {
                logWriter?.flush()
                logWriter?.close()
            }
            logWriter = null
        }
        _uiState.update { it.copy(capturingLog = false, captureLogPath = null) }
        syncBackgroundWork()
        return path
    }

    fun toggleScreenRecord() {
        if (_uiState.value.recording) {
            stopScreenRecord()
        } else {
            startScreenRecord()
        }
    }

    private fun startScreenRecord() {
        val device = _uiState.value.device ?: return
        val executable = DeviceManager.adbExecutablePath.value ?: return
        val ts = LocalDateTime.now().format(FILE_TS_FORMAT)
        val remotePath = "/sdcard/record_$ts.mp4"
        val dir = File(_uiState.value.outputDir).apply { mkdirs() }
        val localVideo = File(dir, "record_$ts.mp4").absolutePath

        var pairedLogPath: String? = null
        if (_uiState.value.recordWithLog && !_uiState.value.capturingLog) {
            pairedLogPath = startCaptureInternal("logcat_$ts.log")
            activePairedLogCapture = pairedLogPath != null
        } else {
            activePairedLogCapture = false
        }

        activeRemotePath = remotePath
        activeLocalVideoPath = localVideo
        _uiState.update { it.copy(recording = true, recordingSeconds = 0) }

        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                _uiState.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
            }
        }

        recordJob = viewModelScope.launch(Dispatchers.IO) {
            val process = ProcessBuilder(listOf(executable, "-s", device.serialNumber, "shell", "screenrecord", remotePath))
                .redirectErrorStream(true)
                .start()
            activeRecordProcess = process
            try {
                process.outputStream.close()
                process.inputStream.bufferedReader().readText()
                process.waitFor()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun stopScreenRecord() {
        val device = _uiState.value.device ?: return
        val executable = DeviceManager.adbExecutablePath.value ?: return
        val remotePath = activeRemotePath ?: return
        val localVideo = activeLocalVideoPath ?: return
        val shouldStopLog = activePairedLogCapture
        activePairedLogCapture = false

        timerJob?.cancel()
        _uiState.update { it.copy(recording = false, recordingSeconds = 0) }

        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                DeviceOperate.shell("pkill -INT screenrecord || killall -INT screenrecord", device)
            }
            activeRecordProcess?.let { proc ->
                runCatching {
                    if (!proc.waitFor(5, TimeUnit.SECONDS)) proc.destroyForcibly()
                }
            }
            activeRecordProcess = null

            val savedLog = if (shouldStopLog) stopCaptureInternal() else null
            val pullOk = runCatching {
                val pullProc = ProcessBuilder(listOf(executable, "-s", device.serialNumber, "pull", remotePath, localVideo))
                    .redirectErrorStream(true)
                    .start()
                pullProc.outputStream.close()
                pullProc.inputStream.bufferedReader().readText()
                pullProc.waitFor() == 0
            }.getOrDefault(false)
            runCatching { DeviceOperate.shell("rm -f $remotePath", device) }

            val msg = when {
                pullOk && savedLog != null -> getString("logcat.record.savedPair", "$localVideo / $savedLog")
                pullOk -> getString("logcat.record.saved", localVideo)
                savedLog != null -> getString("logcat.record.saved", savedLog)
                else -> null
            }
            if (msg != null) _uiState.update { it.copy(message = msg) }
            syncBackgroundWork()
        }
    }

    private fun stopRecordingInternal(discard: Boolean) {
        timerJob?.cancel()
        recordJob?.cancel()
        activeRecordProcess?.let { if (it.isAlive) it.destroyForcibly() }
        activeRecordProcess = null
        activePairedLogCapture = false
        if (discard) {
            activeRemotePath = null
            activeLocalVideoPath = null
            _uiState.update { it.copy(recording = false, recordingSeconds = 0) }
        }
    }

    override fun onCleared() {
        stopStreamJobs()
        stopCaptureInternal()
        stopRecordingInternal(discard = true)
        super.onCleared()
    }
}

private suspend fun currentCoroutineContextIsActive(): Boolean = kotlinx.coroutines.currentCoroutineContext().isActive
