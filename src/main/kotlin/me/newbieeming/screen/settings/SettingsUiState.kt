package me.newbieeming.screen.settings

import me.newbieeming.Config
import me.newbieeming.model.Environment
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ToolInstallProgress
import me.newbieeming.module.UpdateInfo
import me.newbieeming.theme.AppearanceMode
import me.newbieeming.theme.ThemePreset

internal data class SettingsUiState(
    val adbEnvironment: Environment,
    val adbExecutable: String?,
    val installedTools: Map<ManagedTool, String?>,
    val themePreset: ThemePreset = ThemePreset.PrecisionRuled,
    val appearanceMode: AppearanceMode = AppearanceMode.System,
    val navBarPosition: Config.NavBarPosition = Config.NavBarPosition.Top,
    val scrcpyEnvironment: Environment = Environment.System,
    val scrcpyManagedPath: String? = null,
    val scrcpyCustomPath: String? = null,
    val screenshotSaveEnabled: Boolean,
    val screenshotSavePath: String,
    val titleBarAlpha: Float,
    val loadingMinDurationMs: Int,
    val closeBehavior: Config.CloseBehavior,
    val trayBadgeEnabled: Boolean = true,
    val trayMonochromeEnabled: Boolean = true,
    val debugDefaultTab: Config.DebugDefaultTab = Config.DebugDefaultTab.Shortcuts,
    val autoCheckUpdates: Boolean = true,
    val checkingUpdate: Boolean = false,
    val updateStatusMessage: String? = null,
    val updateError: String? = null,
    val availableUpdate: UpdateInfo? = null,
    val switchingAdb: Boolean = false,
    val adbError: String? = null,
    val adbVersion: String? = null,
    val toolDownload: Pair<ManagedTool, ToolInstallProgress>? = null,
    val toolError: Pair<ManagedTool, String>? = null,
    val resetError: String? = null
)
