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
import me.newbieeming.model.Theme
import me.newbieeming.theme.blue
import me.newbieeming.theme.brown
import me.newbieeming.theme.cyan
import me.newbieeming.theme.gray
import me.newbieeming.theme.green
import me.newbieeming.theme.orange
import me.newbieeming.theme.pink
import me.newbieeming.theme.purple
import me.newbieeming.theme.red
import me.newbieeming.theme.yellow
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_AUTO_CHECK_UPDATES
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CLOSE_BEHAVIOR
import me.newbieeming.util.PreferencesUtil.PREFERENCES_DEBUG_DEFAULT_TAB
import me.newbieeming.util.PreferencesUtil.PREFERENCES_THEME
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
        Scrcpy("debug.tab.scrcpy")
    }

    val locale: Locale = Locale.getDefault(Locale.Category.DISPLAY)

    private val strings = PropertiesLocalization.create(STRINGS_NAME)

    val themeList = listOf(
        Theme.System,
        Theme.Light,
        Theme.Night,
        Theme.Other("theme.red", red),
        Theme.Other("theme.orange", orange),
        Theme.Other("theme.yellow", yellow),
        Theme.Other("theme.green", green),
        Theme.Other("theme.cyan", cyan),
        Theme.Other("theme.blue", blue),
        Theme.Other("theme.purple", purple),
        Theme.Other("theme.pink", pink),
        Theme.Other("theme.brown", brown),
        Theme.Other("theme.gray", gray)
    )

    val defaultWindowSizeDp = DpSize(1280.dp, 720.dp)

    private val _windowState = MutableStateFlow(
        WindowState(
            position = WindowPosition.Aligned(Alignment.Center),
            size = resolveWindowSizeDp()
        )
    )

    val windowState = _windowState.asStateFlow()

    private val currentTheme = loadTheme()

    private fun loadTheme(): Theme {
        val saved = PreferencesUtil.get(PREFERENCES_THEME, Theme.System.key)
        themeList.firstOrNull { it.key == saved }?.let { return it }
        val legacyBundles = listOf(Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH).map {
            PropertiesLocalization.create(STRINGS_NAME, it)
        }
        return themeList.firstOrNull { theme -> legacyBundles.any { it.get(theme.key) == saved } }
            ?.also { PreferencesUtil.set(PREFERENCES_THEME, it.key) } ?: Theme.System
    }

    private val _theme = MutableStateFlow(currentTheme)

    val theme = _theme.asStateFlow()

    fun changeTheme(newTheme: Theme) {
        PreferencesUtil.set(PREFERENCES_THEME, newTheme.key)
        _theme.update { newTheme }
    }

    private val _titleBarAlpha = MutableStateFlow(
        PreferencesUtil.get(PREFERENCES_TITLE_BAR_ALPHA, 0.8f)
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
        return DpSize(width.dp, height.dp)
    }

    fun saveCustomWindowSizeDp(size: DpSize) {
        PreferencesUtil.set(PREFERENCES_WINDOW_WIDTH_DP, size.width.value.roundToInt())
        PreferencesUtil.set(PREFERENCES_WINDOW_HEIGHT_DP, size.height.value.roundToInt())
    }

    private fun getRememberWindowSizeDp(): DpSize {
        val width =
            PreferencesUtil.get(PREFERENCES_WINDOW_REMEMBER_WIDTH_DP, defaultWindowSizeDp.width.value)
        val height =
            PreferencesUtil.get(PREFERENCES_WINDOW_REMEMBER_HEIGHT_DP, defaultWindowSizeDp.height.value)
        return DpSize(width.dp, height.dp)
    }

    fun saveRememberWindowSizeDp(size: DpSize) {
        PreferencesUtil.set(PREFERENCES_WINDOW_REMEMBER_WIDTH_DP, size.width.value.roundToInt())
        PreferencesUtil.set(PREFERENCES_WINDOW_REMEMBER_HEIGHT_DP, size.height.value.roundToInt())
    }

    private fun resolveWindowSizeDp(): DpSize {
        return when (getWindowSizeMode()) {
            WindowSizeMode.Follow -> defaultWindowSizeDp
            WindowSizeMode.Remember -> getRememberWindowSizeDp()
            WindowSizeMode.Custom -> getCustomWindowSizeDp()
        }
    }

    fun updateWindowSize(size: DpSize) {
        _windowState.value.size = size
    }
}
