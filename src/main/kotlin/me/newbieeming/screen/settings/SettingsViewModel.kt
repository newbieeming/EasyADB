package me.newbieeming.screen.settings

import androidx.lifecycle.viewModelScope
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openDirectoryPicker
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.path
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.newbieeming.Config
import me.newbieeming.base.BaseViewModel
import me.newbieeming.customerAdbAbsolutePath
import me.newbieeming.ddmlib.AdbTransfer
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.model.Environment
import me.newbieeming.module.AdbConfiguration
import me.newbieeming.module.AppUpdater
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ManagedTools
import me.newbieeming.module.ToolInstallProgress
import me.newbieeming.module.UpdateCheckResult
import me.newbieeming.screenshotSaveAbsolutePath
import me.newbieeming.theme.ThemePreset
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LAST_UPDATE_CHECK_MS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOADING_MIN_DURATION_MS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_PLATFORM_TOOLS_LICENSE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCREENSHOT_SAVE_ENABLED
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCREENSHOT_SAVE_PATH
import org.jetbrains.skiko.hostOs
import kotlin.system.exitProcess

internal class SettingsViewModel : BaseViewModel<SettingsUiState>() {
    private var downloadJob: Job? = null

    override val _uiState = MutableStateFlow(
        SettingsUiState(
            adbEnvironment = AdbConfiguration.environment,
            adbExecutable = DeviceManager.adbExecutablePath.value,
            installedTools = ManagedTool.entries.associateWith(ManagedTools::installedPath),
            themePreset = Config.activeTheme.value.builtInPreset ?: ThemePreset.PrecisionRuled,
            appearanceMode = Config.appearanceMode.value,
            navBarPosition = Config.navBarPosition.value,
            scrcpyEnvironment = ManagedTools.scrcpyEnvironment(),
            scrcpyManagedPath = ManagedTools.scrcpyManagedPath(),
            scrcpyCustomPath = ManagedTools.scrcpyCustomPath(),
            screenshotSaveEnabled = PreferencesUtil.get(PREFERENCES_SCREENSHOT_SAVE_ENABLED, false),
            screenshotSavePath = screenshotSaveAbsolutePath,
            titleBarAlpha = Config.titleBarAlpha.value,
            loadingMinDurationMs = PreferencesUtil.get(PREFERENCES_LOADING_MIN_DURATION_MS, 500),
            closeBehavior = Config.closeBehavior.value,
            trayBadgeEnabled = Config.trayBadgeEnabled.value,
            trayMonochromeEnabled = Config.trayMonochromeEnabled.value,
            debugDefaultTab = Config.debugDefaultTab.value,
            autoCheckUpdates = Config.autoCheckUpdates.value
        )
    )

    init {
        viewModelScope.launch {
            Config.activeTheme.collect { theme ->
                _uiState.update { it.copy(themePreset = theme.builtInPreset ?: ThemePreset.PrecisionRuled) }
            }
        }
        viewModelScope.launch { Config.appearanceMode.collect { mode -> _uiState.update { it.copy(appearanceMode = mode) } } }
        viewModelScope.launch { Config.navBarPosition.collect { position -> _uiState.update { it.copy(navBarPosition = position) } } }
        viewModelScope.launch { Config.titleBarAlpha.collect { alpha -> _uiState.update { it.copy(titleBarAlpha = alpha) } } }
        viewModelScope.launch { Config.closeBehavior.collect { behavior -> _uiState.update { it.copy(closeBehavior = behavior) } } }
        viewModelScope.launch { Config.trayBadgeEnabled.collect { enabled -> _uiState.update { it.copy(trayBadgeEnabled = enabled) } } }
        viewModelScope.launch { Config.trayMonochromeEnabled.collect { enabled -> _uiState.update { it.copy(trayMonochromeEnabled = enabled) } } }
        viewModelScope.launch { Config.debugDefaultTab.collect { tab -> _uiState.update { it.copy(debugDefaultTab = tab) } } }
        viewModelScope.launch { Config.autoCheckUpdates.collect { enabled -> _uiState.update { it.copy(autoCheckUpdates = enabled) } } }
        viewModelScope.launch {
            DeviceManager.adbExecutablePath.collect { path -> _uiState.update { it.copy(adbExecutable = path) } }
        }
    }

    fun onEvent(event: SettingsUiEvent) {
        viewModelScope.launch {
            when (event) {
                is SettingsUiEvent.ThemeSettings.UpdateThemePreset -> {
                    Config.setThemePreset(event.preset)
                    _uiState.update { it.copy(themePreset = event.preset) }
                }
                is SettingsUiEvent.ThemeSettings.UpdateAppearanceMode -> {
                    Config.setAppearanceMode(event.mode)
                    _uiState.update { it.copy(appearanceMode = event.mode) }
                }
                is SettingsUiEvent.AdbSettings -> changeAdb(event)
                is SettingsUiEvent.DownloadTool -> installTool(event.tool)
                is SettingsUiEvent.SelectToolFolder -> selectToolFolder(event.tool)
                is SettingsUiEvent.UpdateScrcpyEnv -> updateScrcpyEnv(event.environment)
                SettingsUiEvent.CancelToolDownload -> downloadJob?.cancel()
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
                is SettingsUiEvent.WindowSettings.UpdateNavBarPosition -> {
                    Config.setNavBarPosition(event.position)
                    _uiState.update { it.copy(navBarPosition = event.position) }
                }
                is SettingsUiEvent.WindowSettings.UpdateCloseBehavior -> {
                    Config.setCloseBehavior(event.behavior)
                    _uiState.update { it.copy(closeBehavior = event.behavior) }
                }
                is SettingsUiEvent.WindowSettings.UpdateTrayBadge -> {
                    Config.setTrayBadgeEnabled(event.enabled)
                    _uiState.update { it.copy(trayBadgeEnabled = event.enabled) }
                }
                is SettingsUiEvent.WindowSettings.UpdateTrayMonochrome -> {
                    Config.setTrayMonochromeEnabled(event.enabled)
                    _uiState.update { it.copy(trayMonochromeEnabled = event.enabled) }
                }
                is SettingsUiEvent.DebugSettings.UpdateDefaultTab -> {
                    Config.setDebugDefaultTab(event.tab)
                    _uiState.update { it.copy(debugDefaultTab = event.tab) }
                }
                is SettingsUiEvent.UpdateSettings.SetAutoCheck -> {
                    Config.setAutoCheckUpdates(event.enabled)
                    _uiState.update { it.copy(autoCheckUpdates = event.enabled) }
                }
                SettingsUiEvent.UpdateSettings.CheckNow -> checkForUpdates()
                SettingsUiEvent.UpdateSettings.DismissDialog -> {
                    _uiState.update { it.copy(availableUpdate = null) }
                }
                SettingsUiEvent.DataManagement.ClearData -> {
                    val themesCleared = withContext(Dispatchers.IO) {
                        Config.themeStore.clearAllCustomThemes()
                    }
                    if (!themesCleared) {
                        _uiState.update { it.copy(resetError = getString("settings.clearData.failed")) }
                        return@launch
                    }
                    withContext(Dispatchers.IO) {
                        PreferencesUtil.clear()
                    }
                    exitProcess(0)
                }
            }
        }
    }

    private suspend fun changeAdb(event: SettingsUiEvent.AdbSettings) {
        if (uiState.value.switchingAdb || uiState.value.toolDownload != null) return
        _uiState.update { it.copy(switchingAdb = true, adbError = null, adbVersion = null) }
        try {
            val targetEnv = when (event) {
                SettingsUiEvent.AdbSettings.Check -> AdbConfiguration.environment
                SettingsUiEvent.AdbSettings.UpdateCustomerAdb -> Environment.Custom
                is SettingsUiEvent.AdbSettings.UpdateAdbEnv -> event.environment
            }
            val customPath = when {
                event == SettingsUiEvent.AdbSettings.UpdateCustomerAdb -> pickAdb() ?: return
                event is SettingsUiEvent.AdbSettings.UpdateAdbEnv && event.environment == Environment.Custom ->
                    customerAdbAbsolutePath.ifEmpty { pickAdb() ?: return }
                else -> null
            }
            val checking = event == SettingsUiEvent.AdbSettings.Check
            val started = withContext(Dispatchers.IO) {
                if (checking) AdbConfiguration.initialize(targetEnv, reuseSystemPath = false)
                else AdbConfiguration.select(targetEnv, customPath)
            }
            val executable = DeviceManager.adbExecutablePath.value
            val version = if (checking && executable != null) {
                withTimeoutOrNull(5_000L) { AdbTransfer.version(executable) }?.let { output ->
                    output.lineSequence().firstOrNull { it.startsWith("Version ") }?.removePrefix("Version ")
                        ?: output.lineSequence().firstOrNull(String::isNotBlank)
                }
            } else null
            _uiState.update {
                it.copy(
                    adbExecutable = executable,
                    adbEnvironment = AdbConfiguration.environment,
                    adbVersion = version,
                    adbError = if (!started && (executable != null || AdbConfiguration.environment != Environment.System) ||
                        checking && executable != null && version.isNullOrBlank()
                    ) {
                        getString("settings.adb.checkFailed")
                    } else null
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            _uiState.update { it.copy(adbError = exception.message ?: exception.javaClass.simpleName) }
        } finally {
            _uiState.update { it.copy(switchingAdb = false) }
        }
    }

    private suspend fun installTool(tool: ManagedTool) {
        if (uiState.value.switchingAdb || downloadJob?.isActive == true) return
        downloadJob = currentCoroutineContext().job
        _uiState.update { it.copy(toolDownload = tool to ToolInstallProgress.Downloading(null), toolError = null) }
        try {
            if (tool == ManagedTool.PlatformTools) PreferencesUtil.set(PREFERENCES_PLATFORM_TOOLS_LICENSE, true)
            ManagedTools.install(tool) { progress ->
                _uiState.update { it.copy(toolDownload = tool to progress) }
            }
            if (tool == ManagedTool.PlatformTools && DeviceManager.adbExecutablePath.value == null) {
                val started = withContext(Dispatchers.IO) { AdbConfiguration.select(Environment.Managed) }
                _uiState.update {
                    it.copy(
                        adbExecutable = DeviceManager.adbExecutablePath.value,
                        adbEnvironment = AdbConfiguration.environment,
                        adbError = if (started) null else getString("settings.adb.checkFailed")
                    )
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            val message = getString("settings.tools.installFailed", exception.message.orEmpty())
            _uiState.update { it.copy(toolError = tool to message) }
        } finally {
            downloadJob = null
            val installed = ManagedTools.installedPath(tool)
            _uiState.update {
                it.copy(
                    toolDownload = null,
                    installedTools = it.installedTools + (tool to installed),
                    scrcpyEnvironment = ManagedTools.scrcpyEnvironment(),
                    scrcpyManagedPath = ManagedTools.scrcpyManagedPath(),
                    scrcpyCustomPath = ManagedTools.scrcpyCustomPath()
                )
            }
        }
    }

    private suspend fun selectToolFolder(tool: ManagedTool) {
        if (uiState.value.switchingAdb || downloadJob?.isActive == true) return
        val directory = FileKit.openDirectoryPicker(title = getString("settings.tools.selectFolder")) ?: return
        _uiState.update { it.copy(toolError = null) }
        try {
            val selectedPath = withContext(Dispatchers.IO) {
                ManagedTools.selectLocalFolder(tool, Path.of(directory.path))
            }
            _uiState.update {
                it.copy(
                    installedTools = it.installedTools + (tool to selectedPath),
                    scrcpyEnvironment = ManagedTools.scrcpyEnvironment(),
                    scrcpyManagedPath = ManagedTools.scrcpyManagedPath(),
                    scrcpyCustomPath = ManagedTools.scrcpyCustomPath()
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            val message = getString("settings.tools.selectFolderFailed", exception.message.orEmpty())
            _uiState.update { it.copy(toolError = tool to message) }
        }
    }

    private suspend fun updateScrcpyEnv(environment: Environment) {
        if (uiState.value.switchingAdb || downloadJob?.isActive == true) return
        if (environment == Environment.Custom && ManagedTools.scrcpyCustomPath() == null) {
            selectToolFolder(ManagedTool.Scrcpy)
            return
        }
        ManagedTools.selectScrcpyEnvironment(environment)
        val installed = ManagedTools.installedPath(ManagedTool.Scrcpy)
        _uiState.update {
            it.copy(
                toolError = null,
                installedTools = it.installedTools + (ManagedTool.Scrcpy to installed),
                scrcpyEnvironment = ManagedTools.scrcpyEnvironment(),
                scrcpyManagedPath = ManagedTools.scrcpyManagedPath(),
                scrcpyCustomPath = ManagedTools.scrcpyCustomPath()
            )
        }
    }

    private suspend fun pickAdb(): String? {
        val file = FileKit.openFilePicker(
            title = getString("settings.adb.selectExecutable"),
            type = if (hostOs.isWindows) FileKitType.File("exe") else FileKitType.File()
        ) ?: return null
        return file.absolutePath()
    }

    private suspend fun checkForUpdates() {
        if (uiState.value.checkingUpdate) return
        _uiState.update { it.copy(checkingUpdate = true, updateStatusMessage = null, updateError = null) }
        try {
            when (val result = AppUpdater.checkForUpdates(Config.buildVersion)) {
                is UpdateCheckResult.UpToDate -> {
                    PreferencesUtil.set(PREFERENCES_LAST_UPDATE_CHECK_MS, System.currentTimeMillis())
                    _uiState.update {
                        it.copy(updateStatusMessage = getString("settings.update.upToDate", result.currentVersion))
                    }
                }
                UpdateCheckResult.NoReleasesYet -> {
                    PreferencesUtil.set(PREFERENCES_LAST_UPDATE_CHECK_MS, System.currentTimeMillis())
                    _uiState.update {
                        it.copy(updateStatusMessage = getString("settings.update.noReleases"))
                    }
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    PreferencesUtil.set(PREFERENCES_LAST_UPDATE_CHECK_MS, System.currentTimeMillis())
                    _uiState.update {
                        it.copy(
                            availableUpdate = result.info,
                            updateStatusMessage = getString("settings.update.available", result.info.version)
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update {
                        it.copy(updateError = getString("settings.update.checkFailed", result.message))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            _uiState.update { it.copy(checkingUpdate = false) }
        }
    }
}
