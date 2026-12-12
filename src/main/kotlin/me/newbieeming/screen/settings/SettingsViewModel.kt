package me.newbieeming.screen.settings

import androidx.lifecycle.viewModelScope
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openDirectoryPicker
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.Config
import me.newbieeming.base.BaseViewModel
import me.newbieeming.customerAdbAbsolutePath
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.model.Environment
import me.newbieeming.screenshotSaveAbsolutePath
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CUSTOMER_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_KEEP_RUNNING_ON_CLOSE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOADING_MIN_DURATION_MS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCREENSHOT_SAVE_ENABLED
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCREENSHOT_SAVE_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_TITLE_BAR_ALPHA
import org.jetbrains.skiko.hostOs
import kotlin.system.exitProcess

class SettingsViewModel : BaseViewModel<SettingsUiState>() {
    override val _uiState = MutableStateFlow(
        SettingsUiState(
            adbPath = DeviceManager.adbPath.value,
            adbExecutable = DeviceManager.adbExecutablePath.value,
            customerAdbPath = customerAdbAbsolutePath,
            theme = Config.theme.value,
            screenshotSaveEnabled = PreferencesUtil.get(PREFERENCES_SCREENSHOT_SAVE_ENABLED, false),
            screenshotSavePath = screenshotSaveAbsolutePath,
            titleBarAlpha = PreferencesUtil.get(PREFERENCES_TITLE_BAR_ALPHA, 0.8f),
            loadingMinDurationMs = PreferencesUtil.get(PREFERENCES_LOADING_MIN_DURATION_MS, 500),
            keepRunningOnClose = PreferencesUtil.get(PREFERENCES_KEEP_RUNNING_ON_CLOSE, true)
        )
    )

    init {
        viewModelScope.launch { Config.theme.collect { theme -> _uiState.update { it.copy(theme = theme) } } }
        viewModelScope.launch { DeviceManager.adbPath.collect { path -> _uiState.update { it.copy(adbPath = path) } } }
        viewModelScope.launch {
            DeviceManager.adbExecutablePath.collect { path -> _uiState.update { it.copy(adbExecutable = path) } }
        }
    }

    fun onEvent(event: SettingsUiEvent) {
        viewModelScope.launch {
            when (event) {
                is SettingsUiEvent.ThemeSettings.UpdateTheme -> {
                    Config.changeTheme(event.theme)
                }
                is SettingsUiEvent.AdbSettings -> changeAdb(event)
                is SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSaveEnabled -> {
                    PreferencesUtil.set(PREFERENCES_SCREENSHOT_SAVE_ENABLED, event.enabled)
                    _uiState.update { it.copy(screenshotSaveEnabled = event.enabled) }
                }
                SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSavePath -> {
                    val directory = FileKit.openDirectoryPicker(title = getString("settings.screenshot.save.select"))
                    if (directory != null) {
                        PreferencesUtil.set(PREFERENCES_SCREENSHOT_SAVE_PATH, directory.path)
                        _uiState.update { it.copy(screenshotSavePath = directory.path) }
                    }
                }
                is SettingsUiEvent.TitleBarSettings.UpdateTitleBarAlpha -> {
                    Config.setTitleBarAlpha(event.alpha)
                    _uiState.update { it.copy(titleBarAlpha = event.alpha) }
                }
                is SettingsUiEvent.LoadingSettings.UpdateLoadingMinDuration -> {
                    val value = event.ms.coerceAtLeast(0)
                    PreferencesUtil.set(PREFERENCES_LOADING_MIN_DURATION_MS, value)
                    _uiState.update { it.copy(loadingMinDurationMs = value) }
                }
                is SettingsUiEvent.WindowSettings.UpdateKeepRunningOnClose -> {
                    PreferencesUtil.set(PREFERENCES_KEEP_RUNNING_ON_CLOSE, event.enabled)
                    _uiState.update { it.copy(keepRunningOnClose = event.enabled) }
                }
                SettingsUiEvent.DataManagement.ClearData -> {
                    PreferencesUtil.clear()
                    exitProcess(0)
                }
            }
        }
    }

    private suspend fun changeAdb(event: SettingsUiEvent.AdbSettings) {
        if (uiState.value.switchingAdb) return
        _uiState.update { it.copy(switchingAdb = true, adbError = null) }
        try {
            val path = when (event) {
                SettingsUiEvent.AdbSettings.UpdateCustomerAdb -> pickAdb() ?: return
                is SettingsUiEvent.AdbSettings.UpdateAdbEnv -> when (event.environment) {
                    Environment.Custom -> customerAdbAbsolutePath.ifEmpty { pickAdb() ?: return }
                    else -> event.environment.path
                }
            }
            if (DeviceManager.adbPath.value != path) withContext(Dispatchers.IO) {
                PreferencesUtil.set(PREFERENCES_ADB_PATH, path)
                DeviceManager.initialize(path)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            _uiState.update { it.copy(adbError = exception.message ?: exception.javaClass.simpleName) }
        } finally {
            _uiState.update { it.copy(switchingAdb = false) }
        }
    }

    private suspend fun pickAdb(): String? {
        val file = FileKit.openFilePicker(
            title = getString("settings.adb.selectExecutable"),
            type = if (hostOs.isWindows) FileKitType.File("exe") else FileKitType.File()
        ) ?: return null
        val path = file.absolutePath()
        Environment.Custom.path = path
        PreferencesUtil.set(PREFERENCES_CUSTOMER_ADB_PATH, path)
        _uiState.update { it.copy(customerAdbPath = path) }
        return path
    }
}
