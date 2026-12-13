package me.newbieeming.screen.settings

import me.newbieeming.Config
import me.newbieeming.model.Environment
import me.newbieeming.model.Theme
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ToolInstallProgress

internal data class SettingsUiState(
    val adbEnvironment: Environment,
    val adbExecutable: String?,
    val installedTools: Map<ManagedTool, String?>,
    val theme: Theme,
    val screenshotSaveEnabled: Boolean,
    val screenshotSavePath: String,
    val titleBarAlpha: Float,
    val loadingMinDurationMs: Int,
    val closeBehavior: Config.CloseBehavior,
    val debugDefaultTab: Config.DebugDefaultTab = Config.DebugDefaultTab.Shortcuts,
    val switchingAdb: Boolean = false,
    val adbError: String? = null,
    val adbVersion: String? = null,
    val toolDownload: Pair<ManagedTool, ToolInstallProgress>? = null,
    val toolError: Pair<ManagedTool, String>? = null
)
