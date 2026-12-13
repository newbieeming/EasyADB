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

internal class ScrcpyViewModel : BaseViewModel<ScrcpyUiState>() {
    override val _uiState = MutableStateFlow(ScrcpyUiState())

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

    fun setMaxSize(size: Int?) = _uiState.update { it.copy(maxSize = size) }
    fun setBitRate(rate: String) = _uiState.update { it.copy(bitRate = rate) }
    fun setMaxFps(fps: Int?) = _uiState.update { it.copy(maxFps = fps) }
    fun setCodec(codec: String) = _uiState.update { it.copy(codec = codec) }
    fun setOrientation(orientation: String?) = _uiState.update { it.copy(orientation = orientation) }
    fun setAudioCodec(codec: String) = _uiState.update { it.copy(audioCodec = codec) }
    fun setTurnScreenOff(v: Boolean) = _uiState.update { it.copy(turnScreenOff = v) }
    fun setStayAwake(v: Boolean) = _uiState.update { it.copy(stayAwake = v) }
    fun setAlwaysOnTop(v: Boolean) = _uiState.update { it.copy(alwaysOnTop = v) }
    fun setBorderless(v: Boolean) = _uiState.update { it.copy(borderless = v) }
    fun setFullscreen(v: Boolean) = _uiState.update { it.copy(fullscreen = v) }
    fun setShowTouches(v: Boolean) = _uiState.update { it.copy(showTouches = v) }
    fun setReadOnly(v: Boolean) = _uiState.update { it.copy(readOnly = v) }
    fun setNoAudio(v: Boolean) = _uiState.update { it.copy(noAudio = v) }
    fun setPowerOffOnClose(v: Boolean) = _uiState.update { it.copy(powerOffOnClose = v) }
    fun setWindowTitle(v: String) = _uiState.update { it.copy(windowTitle = v) }
    fun setExtraArgs(v: String) = _uiState.update { it.copy(extraArgs = v) }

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
