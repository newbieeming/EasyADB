package me.newbieeming.screen.debug

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ManagedTools
import me.newbieeming.module.ScrcpySessionManager
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_ALWAYS_ON_TOP
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_AUDIO_CODEC
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_BIT_RATE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_BORDERLESS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_CODEC
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_EXTRA_ARGS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_FULLSCREEN
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_MAX_FPS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_MAX_SIZE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_NO_AUDIO
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_ORIENTATION
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_READ_ONLY
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_SHOW_TOUCHES
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_STAY_AWAKE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_TURN_SCREEN_OFF
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_WINDOW_TITLE
import kotlinx.coroutines.Dispatchers

internal data class ScrcpyUiState(
    val device: IDevice? = null,
    val scrcpyPath: String? = ManagedTools.installedPath(ManagedTool.Scrcpy),
    val running: Boolean = false,
    val maxSize: Int? = 1280,
    val bitRate: String = "8M",
    val maxFps: Int? = 60,
    val codec: String = "h264",
    val orientation: String? = null,
    val audioCodec: String = "opus",
    val turnScreenOff: Boolean = false,
    val stayAwake: Boolean = true,
    val alwaysOnTop: Boolean = false,
    val borderless: Boolean = false,
    val fullscreen: Boolean = false,
    val showTouches: Boolean = false,
    val readOnly: Boolean = false,
    val noAudio: Boolean = false,
    val powerOffOnClose: Boolean = false,
    val windowTitle: String = "",
    val extraArgs: String = "",
    val consoleLogs: List<String> = emptyList()
)

private val SCRCPY_BIT_RATES = setOf("2M", "4M", "8M", "16M", "24M")
private val SCRCPY_CODECS = setOf("h264", "h265", "av1")
private val SCRCPY_ORIENTATIONS = setOf("0", "90", "180", "270")
private val SCRCPY_AUDIO_CODECS = setOf("opus", "aac", "flac")
private val SCRCPY_MAX_SIZES = setOf(1920, 1280, 1024, 800)
private val SCRCPY_MAX_FPS = setOf(30, 60, 90, 120)

internal fun loadInitialScrcpyState(): ScrcpyUiState {
    val maxSize = PreferencesUtil.get(PREFERENCES_SCRCPY_MAX_SIZE, 1280).takeIf { it in SCRCPY_MAX_SIZES }
    val maxFps = PreferencesUtil.get(PREFERENCES_SCRCPY_MAX_FPS, 60).takeIf { it in SCRCPY_MAX_FPS }
    val bitRate = PreferencesUtil.get(PREFERENCES_SCRCPY_BIT_RATE, "8M").takeIf { it in SCRCPY_BIT_RATES } ?: "8M"
    val codec = PreferencesUtil.get(PREFERENCES_SCRCPY_CODEC, "h264").takeIf { it in SCRCPY_CODECS } ?: "h264"
    val orientation = PreferencesUtil.get(PREFERENCES_SCRCPY_ORIENTATION, "").takeIf { it in SCRCPY_ORIENTATIONS }
    val audioCodec = PreferencesUtil.get(PREFERENCES_SCRCPY_AUDIO_CODEC, "opus")
        .takeIf { it in SCRCPY_AUDIO_CODECS } ?: "opus"

    return ScrcpyUiState(
        maxSize = maxSize,
        bitRate = bitRate,
        maxFps = maxFps,
        codec = codec,
        orientation = orientation,
        audioCodec = audioCodec,
        turnScreenOff = PreferencesUtil.get(PREFERENCES_SCRCPY_TURN_SCREEN_OFF, false),
        stayAwake = PreferencesUtil.get(PREFERENCES_SCRCPY_STAY_AWAKE, true),
        alwaysOnTop = PreferencesUtil.get(PREFERENCES_SCRCPY_ALWAYS_ON_TOP, false),
        borderless = PreferencesUtil.get(PREFERENCES_SCRCPY_BORDERLESS, false),
        fullscreen = PreferencesUtil.get(PREFERENCES_SCRCPY_FULLSCREEN, false),
        showTouches = PreferencesUtil.get(PREFERENCES_SCRCPY_SHOW_TOUCHES, false),
        readOnly = PreferencesUtil.get(PREFERENCES_SCRCPY_READ_ONLY, false),
        noAudio = PreferencesUtil.get(PREFERENCES_SCRCPY_NO_AUDIO, false),
        powerOffOnClose = PreferencesUtil.get(PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE, false),
        windowTitle = PreferencesUtil.get(PREFERENCES_SCRCPY_WINDOW_TITLE, ""),
        extraArgs = PreferencesUtil.get(PREFERENCES_SCRCPY_EXTRA_ARGS, "")
    )
}

internal class ScrcpyViewModel : BaseViewModel<ScrcpyUiState>() {
    override val _uiState = MutableStateFlow(loadInitialScrcpyState())

    init {
        viewModelScope.launch {
            combine(
                DeviceManager.device,
                ScrcpySessionManager.mirroringSerials,
                ScrcpySessionManager.consoleLogs
            ) { device, activeSerials, logs ->
                Triple(device, device?.serialNumber in activeSerials, logs)
            }.collectLatest { (device, running, logs) ->
                _uiState.update {
                    it.copy(
                        device = device,
                        running = running,
                        consoleLogs = logs,
                        scrcpyPath = ManagedTools.installedPath(ManagedTool.Scrcpy)
                    )
                }
            }
        }
    }

    fun refreshToolPath() {
        _uiState.update { it.copy(scrcpyPath = ManagedTools.installedPath(ManagedTool.Scrcpy)) }
    }

    private inline fun updatePref(key: String, value: Any, crossinline update: (ScrcpyUiState) -> ScrcpyUiState) {
        PreferencesUtil.set(key, value)
        _uiState.update { update(it) }
    }

    fun setMaxSize(size: Int?) = updatePref(PREFERENCES_SCRCPY_MAX_SIZE, size ?: -1) { it.copy(maxSize = size) }
    fun setBitRate(rate: String) = updatePref(PREFERENCES_SCRCPY_BIT_RATE, rate) { it.copy(bitRate = rate) }
    fun setMaxFps(fps: Int?) = updatePref(PREFERENCES_SCRCPY_MAX_FPS, fps ?: -1) { it.copy(maxFps = fps) }
    fun setCodec(codec: String) = updatePref(PREFERENCES_SCRCPY_CODEC, codec) { it.copy(codec = codec) }
    fun setOrientation(orientation: String?) =
        updatePref(PREFERENCES_SCRCPY_ORIENTATION, orientation.orEmpty()) { it.copy(orientation = orientation) }
    fun setAudioCodec(codec: String) = updatePref(PREFERENCES_SCRCPY_AUDIO_CODEC, codec) { it.copy(audioCodec = codec) }
    fun setTurnScreenOff(v: Boolean) = updatePref(PREFERENCES_SCRCPY_TURN_SCREEN_OFF, v) { it.copy(turnScreenOff = v) }
    fun setStayAwake(v: Boolean) = updatePref(PREFERENCES_SCRCPY_STAY_AWAKE, v) { it.copy(stayAwake = v) }
    fun setAlwaysOnTop(v: Boolean) = updatePref(PREFERENCES_SCRCPY_ALWAYS_ON_TOP, v) { it.copy(alwaysOnTop = v) }
    fun setBorderless(v: Boolean) = updatePref(PREFERENCES_SCRCPY_BORDERLESS, v) { it.copy(borderless = v) }
    fun setFullscreen(v: Boolean) = updatePref(PREFERENCES_SCRCPY_FULLSCREEN, v) { it.copy(fullscreen = v) }
    fun setShowTouches(v: Boolean) = updatePref(PREFERENCES_SCRCPY_SHOW_TOUCHES, v) { it.copy(showTouches = v) }
    fun setReadOnly(v: Boolean) = updatePref(PREFERENCES_SCRCPY_READ_ONLY, v) { it.copy(readOnly = v) }
    fun setNoAudio(v: Boolean) = updatePref(PREFERENCES_SCRCPY_NO_AUDIO, v) { it.copy(noAudio = v) }
    fun setPowerOffOnClose(v: Boolean) =
        updatePref(PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE, v) { it.copy(powerOffOnClose = v) }
    fun setWindowTitle(v: String) = updatePref(PREFERENCES_SCRCPY_WINDOW_TITLE, v) { it.copy(windowTitle = v) }
    fun setExtraArgs(v: String) = updatePref(PREFERENCES_SCRCPY_EXTRA_ARGS, v) { it.copy(extraArgs = v) }

    fun sendKey(keyCode: Int) {
        val device = _uiState.value.device ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { DeviceOperate.inputKey(keyCode, device) }
        }
    }

    fun rotateScreen(clockwise: Boolean) {
        val device = _uiState.value.device ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val current = DeviceOperate.queryShell("settings get system user_rotation", device)
                    .trim().toIntOrNull() ?: 0
                val next = if (clockwise) (current + 1) % 4 else (current + 3) % 4
                DeviceOperate.shell("settings put system accelerometer_rotation 0 && settings put system user_rotation $next", device)
            }
        }
    }

    fun setAutoRotate(enabled: Boolean) {
        val device = _uiState.value.device ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val value = if (enabled) 1 else 0
                DeviceOperate.shell("settings put system accelerometer_rotation $value", device)
            }
        }
    }

    fun controlStatusBar(expand: Boolean) {
        val device = _uiState.value.device ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { DeviceOperate.controlStatusbar(expand, device) }
        }
    }

    fun toggleMirror() {
        val state = _uiState.value
        val device = state.device ?: return
        if (state.running) {
            ScrcpySessionManager.stop(device.serialNumber)
            return
        }
        val scrcpy = ManagedTools.installedPath(ManagedTool.Scrcpy) ?: return
        val args = buildList {
            add(scrcpy)
            add("-s")
            add(device.serialNumber)
            state.maxSize?.let { add("--max-size=$it") }
            add("--video-bit-rate=${state.bitRate}")
            state.maxFps?.let { add("--max-fps=$it") }
            add("--video-codec=${state.codec}")
            state.orientation?.let { add("--orientation=$it") }
            if (state.noAudio) {
                add("--no-audio")
            } else if (state.audioCodec != "opus") {
                add("--audio-codec=${state.audioCodec}")
            }
            if (state.turnScreenOff) add("--turn-screen-off")
            if (state.stayAwake) add("--stay-awake")
            if (state.alwaysOnTop) add("--always-on-top")
            if (state.borderless) add("--window-borderless")
            if (state.fullscreen) add("--fullscreen")
            if (state.showTouches) add("--show-touches")
            if (state.readOnly) add("--no-control")
            if (state.powerOffOnClose) add("--power-off-on-close")
            if (state.windowTitle.isNotBlank()) add("--window-title=${state.windowTitle.trim()}")
            if (state.extraArgs.isNotBlank()) {
                addAll(state.extraArgs.trim().split(Regex("\\s+")).filter(String::isNotBlank))
            }
        }
        ScrcpySessionManager.start(device.serialNumber, args, DeviceManager.adbExecutablePath.value)
    }
}
