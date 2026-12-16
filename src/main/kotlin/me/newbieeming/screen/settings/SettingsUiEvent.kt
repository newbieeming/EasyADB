package me.newbieeming.screen.settings

import me.newbieeming.Config
import me.newbieeming.model.Environment
import me.newbieeming.module.ManagedTool
import me.newbieeming.theme.AppearanceMode
import me.newbieeming.theme.ThemePreset

internal sealed class SettingsUiEvent {
    // 主题设置相关事件
    sealed class ThemeSettings : SettingsUiEvent() {
        data class UpdateThemePreset(val preset: ThemePreset) : ThemeSettings()
        data class UpdateAppearanceMode(val mode: AppearanceMode) : ThemeSettings()
    }

    // ADB环境设置相关事件
    sealed class AdbSettings : SettingsUiEvent() {
        data class UpdateAdbEnv(val environment: Environment) : AdbSettings()
        data object UpdateCustomerAdb : AdbSettings()
        data object Check : AdbSettings()
    }

    data class DownloadTool(val tool: ManagedTool) : SettingsUiEvent()
    data class SelectToolFolder(val tool: ManagedTool) : SettingsUiEvent()
    data class UpdateScrcpyEnv(val environment: Environment) : SettingsUiEvent()
    data object CancelToolDownload : SettingsUiEvent()

    // 截图设置相关事件
    sealed class ScreenshotSettings : SettingsUiEvent() {
        data class UpdateScreenshotSaveEnabled(val enabled: Boolean) : ScreenshotSettings()
        data object UpdateScreenshotSavePath : ScreenshotSettings()
    }

    // 标题栏透明度设置相关事件
    sealed class TitleBarSettings : SettingsUiEvent() {
        data class UpdateTitleBarAlpha(val alpha: Float) : TitleBarSettings()
    }

    // 启动 Loading 设置相关事件
    sealed class LoadingSettings : SettingsUiEvent() {
        data class UpdateLoadingMinDuration(val ms: Int) : LoadingSettings()
    }

    // 窗口设置相关事件
    sealed class WindowSettings : SettingsUiEvent() {
        data class UpdateNavBarPosition(val position: Config.NavBarPosition) : WindowSettings()
        data class UpdateCloseBehavior(val behavior: Config.CloseBehavior) : WindowSettings()
        data class UpdateTrayBadge(val enabled: Boolean) : WindowSettings()
        data class UpdateTrayMonochrome(val enabled: Boolean) : WindowSettings()
    }

    // 调试默认 Tab 设置
    sealed class DebugSettings : SettingsUiEvent() {
        data class UpdateDefaultTab(val tab: Config.DebugDefaultTab) : DebugSettings()
    }

    // 应用更新相关事件
    sealed class UpdateSettings : SettingsUiEvent() {
        data class SetAutoCheck(val enabled: Boolean) : UpdateSettings()
        data object CheckNow : UpdateSettings()
        data object DismissDialog : UpdateSettings()
    }

    // 数据管理相关事件
    sealed class DataManagement : SettingsUiEvent() {
        data object ClearData : DataManagement()
    }
}
