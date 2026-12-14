package me.newbieeming.util

import com.russhwolf.settings.PreferencesSettings
import me.newbieeming.nodeName
import java.util.prefs.Preferences

object PreferencesUtil {
    private val settings = PreferencesSettings(Preferences.userRoot().node(nodeName))

    /**
     * 选中的adb路径
     */
    const val PREFERENCES_ADB_PATH = "settings.adb_path"
    const val PREFERENCES_SYSTEM_ADB_EXECUTABLE = "settings.system_adb_executable"
    const val PREFERENCES_PLATFORM_TOOLS_LICENSE = "settings.tools.platform_tools.license"

    /**
     * 自定义的adb路径
     */
    const val PREFERENCES_CUSTOMER_ADB_PATH = "settings.customer_adb_path"

    /**
     * 截图保存路径
     */
    const val PREFERENCES_SCREENSHOT_SAVE_PATH = "settings.screenshot_save_path"

    /**
     * 截图保存开关
     */
    const val PREFERENCES_SCREENSHOT_SAVE_ENABLED = "settings.screenshot_save_enabled"


    /**
     * 选中的主题
     */
    const val PREFERENCES_THEME = "settings.theme"

    /**
     * 主题方案（PrecisionRuled / ObsidianBlue / TransitIndigo）
     */
    const val PREFERENCES_THEME_PRESET = "settings.theme.preset"

    /**
     * 明暗外观模式（System / Light / Dark）
     */
    const val PREFERENCES_APPEARANCE_MODE = "settings.theme.appearance_mode"

    /**
     * 导航菜单栏位置（Left / Top）
     */
    const val PREFERENCES_NAV_BAR_POSITION = "settings.nav.position"

    /**
     * 标题栏透明度（0.0f ~ 1.0f）
     */
    const val PREFERENCES_TITLE_BAR_ALPHA = "settings.title_bar_alpha"

    /**
     * Loading最短显示时长（ms），应用本身启动时间之外额外等待的时长
     */
    const val PREFERENCES_LOADING_MIN_DURATION_MS = "settings.loading_min_duration_ms"

    /**
     * 关闭主窗口时的操作方式（Ask / MinimizeToTray / Exit）
     */
    const val PREFERENCES_CLOSE_BEHAVIOR = "settings.window.close_behavior"

    /**
     * 系统托盘图标显示已连接设备数量角标
     */
    const val PREFERENCES_TRAY_BADGE_ENABLED = "settings.tray.badge_enabled"

    /**
     * 系统托盘图标使用黑白单色样式
     */
    const val PREFERENCES_TRAY_MONOCHROME_ENABLED = "settings.tray.monochrome_enabled"

    /**
     * 调试页默认打开的 Tab（Shortcuts / Logcat / Scrcpy）
     */
    const val PREFERENCES_DEBUG_DEFAULT_TAB = "settings.debug.default_tab"

    /**
     * 启动时自动检查更新
     */
    const val PREFERENCES_AUTO_CHECK_UPDATES = "settings.update.auto_check"

    /**
     * 已跳过的更新版本号
     */
    const val PREFERENCES_SKIPPED_UPDATE_VERSION = "settings.update.skipped_version"

    /**
     * 上次自动检查更新时间戳（ms）
     */
    const val PREFERENCES_LAST_UPDATE_CHECK_MS = "settings.update.last_check_ms"

    /**
     * 窗口大小模式
     */
    const val PREFERENCES_WINDOW_SIZE_MODE = "settings.window_size.mode"

    /**
     * 自定义窗口宽高（dp）
     */
    const val PREFERENCES_WINDOW_WIDTH_DP = "settings.window_size.width_dp"
    const val PREFERENCES_WINDOW_HEIGHT_DP = "settings.window_size.height_dp"

    /**
     * 记住窗口宽高（dp）
     */
    const val PREFERENCES_WINDOW_REMEMBER_WIDTH_DP = "settings.window_size.remember_width_dp"
    const val PREFERENCES_WINDOW_REMEMBER_HEIGHT_DP = "settings.window_size.remember_height_dp"

    /**
     * 应用管理页面的过滤器
     */
    const val PREFERENCES_APP_FILTER = "app.filter"

    /**
     * 应用管理页面的自动刷新开关
     */
    const val PREFERENCES_APP_AUTO = "app.auto"
    const val PREFERENCES_APP_THIRD = "app.third"

    /**
     * 应用管理页面的显示模式
     */
    const val PREFERENCES_APP_MODE = "app.mode"

    /**
     * 文件管理收藏夹路径列表
     */
    private const val PREFERENCES_FILE_FAVORITES = "file.favorites"

    fun set(key: String, value: Any) {
        when (value) {
            is Boolean -> settings.putBoolean(key, value)
            is Int -> settings.putInt(key, value)
            is Float -> settings.putFloat(key, value)
            is Long -> settings.putLong(key, value)
            is Double -> settings.putDouble(key, value)
            is String -> settings.putString(key, value)
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> get(key: String, default: T): T {
        return when (default) {
            is Boolean -> settings.getBoolean(key, default)
            is Int -> settings.getInt(key, default)
            is Float -> settings.getFloat(key, default)
            is Long -> settings.getLong(key, default)
            is Double -> settings.getDouble(key, default)
            is String -> settings.getString(key, default)
            else -> default
        } as T
    }

    fun clear() {
        settings.clear()
    }

    /**
     * 获取收藏夹路径列表
     */
    fun getFavorites(): List<String> {
        val favoritesString = get(PREFERENCES_FILE_FAVORITES, "")
        return if (favoritesString.isEmpty()) {
            emptyList()
        } else {
            favoritesString.split("|").filter { it.isNotEmpty() }
        }
    }

    fun setFavorites(paths: Collection<String>) {
        set(PREFERENCES_FILE_FAVORITES, paths.distinct().joinToString("|"))
    }

    /**
     * 添加路径到收藏夹
     */
    fun addFavorite(path: String) {
        val favorites = getFavorites().toMutableList()
        if (!favorites.contains(path)) {
            favorites.add(path)
            set(PREFERENCES_FILE_FAVORITES, favorites.joinToString("|"))
        }
    }

    /**
     * 从收藏夹移除路径
     */
    fun removeFavorite(path: String) {
        val favorites = getFavorites().toMutableList()
        if (favorites.remove(path)) {
            set(PREFERENCES_FILE_FAVORITES, favorites.joinToString("|"))
        }
    }

    /**
     * 检查路径是否在收藏夹中
     */
    fun isFavorite(path: String): Boolean {
        return getFavorites().contains(path)
    }
}
