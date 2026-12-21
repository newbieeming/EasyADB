package me.newbieeming

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.newbieeming.locale.PropertiesLocalization
import me.newbieeming.theme.AppearanceMode
import me.newbieeming.theme.CustomThemeRepository
import me.newbieeming.theme.ThemeDefinition
import me.newbieeming.theme.ThemePreferencesStore
import me.newbieeming.theme.ThemePreset
import me.newbieeming.theme.ThemeStore
import me.newbieeming.util.PreferencesUtil
import java.io.File
import me.newbieeming.util.PreferencesUtil.PREFERENCES_APPEARANCE_MODE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_AUTO_CHECK_UPDATES
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CLOSE_BEHAVIOR
import me.newbieeming.util.PreferencesUtil.PREFERENCES_DEBUG_DEFAULT_TAB
import me.newbieeming.util.PreferencesUtil.PREFERENCES_NAV_BAR_POSITION
import me.newbieeming.util.PreferencesUtil.PREFERENCES_THEME
import me.newbieeming.util.PreferencesUtil.PREFERENCES_THEME_PRESET
import me.newbieeming.util.PreferencesUtil.PREFERENCES_TITLE_BAR_ALPHA
import me.newbieeming.util.PreferencesUtil.PREFERENCES_TRAY_BADGE_ENABLED
import me.newbieeming.util.PreferencesUtil.PREFERENCES_TRAY_MONOCHROME_ENABLED
import me.newbieeming.util.PreferencesUtil.PREFERENCES_WINDOW_HEIGHT_DP
import me.newbieeming.util.PreferencesUtil.PREFERENCES_WINDOW_REMEMBER_HEIGHT_DP
import me.newbieeming.util.PreferencesUtil.PREFERENCES_WINDOW_REMEMBER_WIDTH_DP
import me.newbieeming.util.PreferencesUtil.PREFERENCES_WINDOW_SIZE_MODE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_WINDOW_WIDTH_DP
import java.util.*
import kotlin.math.roundToInt

object Config {
    const val STRINGS_NAME = "strings"
    val buildVersion: String by lazy {
        System.getProperty("build_version")?.takeIf(String::isNotBlank) ?: strings.get("settings.versionUnknown")
    }
    enum class WindowSizeMode {
        Follow,
        Remember,
        Custom
    }

    enum class CloseBehavior {
        Ask,
        MinimizeToTray,
        Exit
    }

    enum class DebugDefaultTab(val titleKey: String) {
        Shortcuts("debug.tab.shortcuts"),
        Logcat("debug.tab.logcat"),
        Scrcpy("debug.tab.scrcpy"),
        Broadcast("debug.tab.broadcast")
    }

    enum class NavBarPosition(val titleKey: String) {
        Left("settings.nav.left"),
        Top("settings.nav.top")
    }

    val locale: Locale = Locale.getDefault(Locale.Category.DISPLAY)

    private val strings = PropertiesLocalization.create(STRINGS_NAME)

    val defaultWindowSizeDp = DpSize(1280.dp, 720.dp)
    val minWindowSizeDp = DpSize(900.dp, 600.dp)

    fun clampWindowSize(size: DpSize): DpSize = DpSize(
        width = size.width.coerceAtLeast(minWindowSizeDp.width),
        height = size.height.coerceAtLeast(minWindowSizeDp.height)
    )

    private val _windowState = MutableStateFlow(
        WindowState(
            position = WindowPosition.Aligned(Alignment.Center),
            size = resolveWindowSizeDp()
        )
    )

    val windowState = _windowState.asStateFlow()

    val themeStore: ThemeStore by lazy {
        ThemeStore(
            preferences = object : ThemePreferencesStore {
                override fun getSelectedThemeId(): String? =
                    PreferencesUtil.get(PREFERENCES_THEME_PRESET, "").takeIf { it.isNotBlank() }

                override fun setSelectedThemeId(id: String) {
                    PreferencesUtil.set(PREFERENCES_THEME_PRESET, id)
                }

                override fun getAppearanceMode(): AppearanceMode {
                    val saved = PreferencesUtil.get(PREFERENCES_APPEARANCE_MODE, "")
                    AppearanceMode.entries.firstOrNull { it.name == saved }?.let { return it }
                    return when (PreferencesUtil.get(PREFERENCES_THEME, "")) {
                        "theme.light", "浅色", "浅色模式", "Light Mode", "Light" -> AppearanceMode.Light
                        "theme.night", "深色", "深色模式", "Dark Mode", "Dark" -> AppearanceMode.Dark
                        else -> AppearanceMode.System
                    }
                }

                override fun setAppearanceMode(mode: AppearanceMode) {
                    PreferencesUtil.set(PREFERENCES_APPEARANCE_MODE, mode.name)
                }
            },
            repository = CustomThemeRepository(File(appStorageAbsolutePath, "themes"))
        )
    }

    val activeTheme get() = themeStore.activeTheme
    val selectedThemeId get() = themeStore.selectedThemeId
    val appearanceMode get() = themeStore.appearanceMode

    fun setThemeId(themeId: String) = themeStore.selectTheme(themeId)

    fun setThemePreset(preset: ThemePreset) = themeStore.selectPreset(preset)

    fun setAppearanceMode(mode: AppearanceMode) = themeStore.setAppearanceMode(mode)

    private val _navBarPosition = MutableStateFlow(loadNavBarPosition())
    val navBarPosition = _navBarPosition.asStateFlow()

    private fun loadNavBarPosition(): NavBarPosition {
        val name = PreferencesUtil.get(PREFERENCES_NAV_BAR_POSITION, NavBarPosition.Top.name)
        return NavBarPosition.entries.firstOrNull { it.name == name } ?: NavBarPosition.Top
    }

    fun setNavBarPosition(position: NavBarPosition) {
        PreferencesUtil.set(PREFERENCES_NAV_BAR_POSITION, position.name)
        _navBarPosition.update { position }
    }

    private val _titleBarAlpha = MutableStateFlow(
        PreferencesUtil.get(PREFERENCES_TITLE_BAR_ALPHA, 1.0f)
    )

    val titleBarAlpha = _titleBarAlpha.asStateFlow()

    fun setTitleBarAlpha(alpha: Float) {
        val clamped = alpha.coerceIn(0f, 1f)
        PreferencesUtil.set(PREFERENCES_TITLE_BAR_ALPHA, clamped)
        _titleBarAlpha.update { clamped }
    }

    private val _closeBehavior = MutableStateFlow(loadCloseBehavior())

    val closeBehavior = _closeBehavior.asStateFlow()

    private fun loadCloseBehavior(): CloseBehavior {
        val name = PreferencesUtil.get(PREFERENCES_CLOSE_BEHAVIOR, CloseBehavior.Ask.name)
        return CloseBehavior.entries.firstOrNull { it.name == name } ?: CloseBehavior.Ask
    }

    fun setCloseBehavior(behavior: CloseBehavior) {
        PreferencesUtil.set(PREFERENCES_CLOSE_BEHAVIOR, behavior.name)
        _closeBehavior.update { behavior }
    }

    private val _debugDefaultTab = MutableStateFlow(loadDebugDefaultTab())

    val debugDefaultTab = _debugDefaultTab.asStateFlow()

    private fun loadDebugDefaultTab(): DebugDefaultTab {
        val name = PreferencesUtil.get(PREFERENCES_DEBUG_DEFAULT_TAB, DebugDefaultTab.Shortcuts.name)
        return DebugDefaultTab.entries.firstOrNull { it.name == name } ?: DebugDefaultTab.Shortcuts
    }

    fun setDebugDefaultTab(tab: DebugDefaultTab) {
        PreferencesUtil.set(PREFERENCES_DEBUG_DEFAULT_TAB, tab.name)
        _debugDefaultTab.update { tab }
    }

    private val _autoCheckUpdates = MutableStateFlow(PreferencesUtil.get(PREFERENCES_AUTO_CHECK_UPDATES, true))
    val autoCheckUpdates = _autoCheckUpdates.asStateFlow()

    fun setAutoCheckUpdates(enabled: Boolean) {
        PreferencesUtil.set(PREFERENCES_AUTO_CHECK_UPDATES, enabled)
        _autoCheckUpdates.update { enabled }
    }

    private val _trayBadgeEnabled = MutableStateFlow(PreferencesUtil.get(PREFERENCES_TRAY_BADGE_ENABLED, true))
    val trayBadgeEnabled = _trayBadgeEnabled.asStateFlow()

    fun setTrayBadgeEnabled(enabled: Boolean) {
        PreferencesUtil.set(PREFERENCES_TRAY_BADGE_ENABLED, enabled)
        _trayBadgeEnabled.update { enabled }
    }

    private val _trayMonochromeEnabled = MutableStateFlow(PreferencesUtil.get(PREFERENCES_TRAY_MONOCHROME_ENABLED, true))
    val trayMonochromeEnabled = _trayMonochromeEnabled.asStateFlow()

    fun setTrayMonochromeEnabled(enabled: Boolean) {
        PreferencesUtil.set(PREFERENCES_TRAY_MONOCHROME_ENABLED, enabled)
        _trayMonochromeEnabled.update { enabled }
    }

    fun getWindowSizeMode(): WindowSizeMode {
        val modeName = PreferencesUtil.get(PREFERENCES_WINDOW_SIZE_MODE, WindowSizeMode.Follow.name)
        return WindowSizeMode.entries.firstOrNull { it.name == modeName } ?: WindowSizeMode.Follow
    }

    fun setWindowSizeMode(mode: WindowSizeMode) {
        PreferencesUtil.set(PREFERENCES_WINDOW_SIZE_MODE, mode.name)
    }

    fun getCustomWindowSizeDp(): DpSize {
        val width =
            PreferencesUtil.get(PREFERENCES_WINDOW_WIDTH_DP, defaultWindowSizeDp.width.value)
        val height =
            PreferencesUtil.get(PREFERENCES_WINDOW_HEIGHT_DP, defaultWindowSizeDp.height.value)
        return clampWindowSize(DpSize(width.dp, height.dp))
    }

    fun saveCustomWindowSizeDp(size: DpSize) {
        val clamped = clampWindowSize(size)
        PreferencesUtil.set(PREFERENCES_WINDOW_WIDTH_DP, clamped.width.value.roundToInt())
        PreferencesUtil.set(PREFERENCES_WINDOW_HEIGHT_DP, clamped.height.value.roundToInt())
    }

    private fun getRememberWindowSizeDp(): DpSize {
        val width =
            PreferencesUtil.get(PREFERENCES_WINDOW_REMEMBER_WIDTH_DP, defaultWindowSizeDp.width.value)
        val height =
            PreferencesUtil.get(PREFERENCES_WINDOW_REMEMBER_HEIGHT_DP, defaultWindowSizeDp.height.value)
        return clampWindowSize(DpSize(width.dp, height.dp))
    }

    fun saveRememberWindowSizeDp(size: DpSize) {
        val clamped = clampWindowSize(size)
        PreferencesUtil.set(PREFERENCES_WINDOW_REMEMBER_WIDTH_DP, clamped.width.value.roundToInt())
        PreferencesUtil.set(PREFERENCES_WINDOW_REMEMBER_HEIGHT_DP, clamped.height.value.roundToInt())
    }

    private fun resolveWindowSizeDp(): DpSize {
        return clampWindowSize(
            when (getWindowSizeMode()) {
                WindowSizeMode.Follow -> defaultWindowSizeDp
                WindowSizeMode.Remember -> getRememberWindowSizeDp()
                WindowSizeMode.Custom -> getCustomWindowSizeDp()
            }
        )
    }

    fun updateWindowSize(size: DpSize) {
        _windowState.value.size = clampWindowSize(size)
    }
}
