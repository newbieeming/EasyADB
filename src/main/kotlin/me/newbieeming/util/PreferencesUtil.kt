package me.newbieeming.util

import com.russhwolf.settings.PreferencesSettings
import me.newbieeming.nodeName
import me.newbieeming.screen.file.FileViewMode
import me.newbieeming.screen.file.GRID_ZOOM_DEFAULT
import me.newbieeming.screen.file.clampGridZoom
import java.util.prefs.Preferences

object PreferencesUtil {
    private val settings = PreferencesSettings(Preferences.userRoot().node(nodeName))

    /**
     * ADB 来源模式（System / Managed / Custom）、旧版兼容路径与缓存的系统全路径
     */
    const val PREFERENCES_ADB_SOURCE = "settings.adb.source"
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

    /** 文件侧边栏展开状态 */
    const val PREFERENCES_FILE_SIDEBAR_EXPANDED = "file.sidebar.expanded"

    /** 文件列表视图模式（List / Grid） */
    const val PREFERENCES_FILE_VIEW_MODE = "file.view_mode"

    /** 文件图标视图缩放比例（0.70f ~ 1.80f） */
    const val PREFERENCES_FILE_GRID_ICON_SCALE = "file.grid_icon_size"

    /** 文件预览自动换行状态 */
    const val PREFERENCES_FILE_PREVIEW_WRAP = "file.preview.wrap"

    /** 文件预览代码缩略图展开状态 */
    const val PREFERENCES_FILE_PREVIEW_MINIMAP_EXPANDED = "file.preview.minimap_expanded"

    /** 文件预览文本字体大小 */
    const val PREFERENCES_FILE_PREVIEW_FONT_SIZE = "file.preview.font_size"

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
     * scrcpy 来源模式（System / Managed / Custom）与自定义路径
     */
    const val PREFERENCES_SCRCPY_SOURCE = "settings.scrcpy.source"
    const val PREFERENCES_SCRCPY_CUSTOM_PATH = "settings.scrcpy.custom_path"

    /**
     * 调试页默认打开的 Tab（Shortcuts / Logcat / Scrcpy）
     */
    const val PREFERENCES_DEBUG_DEFAULT_TAB = "settings.debug.default_tab"

    /**
     * 主页 - 无线调试端口记忆值（默认 5555）
     */
    const val PREFERENCES_WIRELESS_DEBUG_PORT = "home.wireless_debug_port"

    /**
     * 调试 - 快捷指令输入框内容（JSON Map<uuid, value>）
     */
    const val PREFERENCES_DEBUG_SHORTCUT_INPUTS = "debug.shortcuts.input_values"

    /**
     * 调试 - Logcat 过滤、滚动、录制与保存目录偏好
     */
    const val PREFERENCES_LOGCAT_MIN_LEVEL = "debug.logcat.min_level"
    const val PREFERENCES_LOGCAT_QUERY = "debug.logcat.query"
    const val PREFERENCES_LOGCAT_AUTO_SCROLL = "debug.logcat.auto_scroll"
    const val PREFERENCES_LOGCAT_RECORD_WITH_LOG = "debug.logcat.record_with_log"
    const val PREFERENCES_LOGCAT_OUTPUT_DIR = "debug.logcat.output_dir"
    const val PREFERENCES_LOGCAT_FIND_MATCH_CASE = "debug.logcat.find.match_case"
    const val PREFERENCES_LOGCAT_FIND_WHOLE_WORD = "debug.logcat.find.whole_word"
    const val PREFERENCES_LOGCAT_FIND_REGEX = "debug.logcat.find.regex"

    /**
     * 调试 - scrcpy 投屏视频与行为配置
     */
    const val PREFERENCES_SCRCPY_MAX_SIZE = "debug.scrcpy.max_size"
    const val PREFERENCES_SCRCPY_BIT_RATE = "debug.scrcpy.bit_rate"
    const val PREFERENCES_SCRCPY_MAX_FPS = "debug.scrcpy.max_fps"
    const val PREFERENCES_SCRCPY_CODEC = "debug.scrcpy.codec"
    const val PREFERENCES_SCRCPY_ORIENTATION = "debug.scrcpy.orientation"
    const val PREFERENCES_SCRCPY_AUDIO_CODEC = "debug.scrcpy.audio_codec"
    const val PREFERENCES_SCRCPY_TURN_SCREEN_OFF = "debug.scrcpy.turn_screen_off"
    const val PREFERENCES_SCRCPY_STAY_AWAKE = "debug.scrcpy.stay_awake"
    const val PREFERENCES_SCRCPY_ALWAYS_ON_TOP = "debug.scrcpy.always_on_top"
    const val PREFERENCES_SCRCPY_BORDERLESS = "debug.scrcpy.borderless"
    const val PREFERENCES_SCRCPY_FULLSCREEN = "debug.scrcpy.fullscreen"
    const val PREFERENCES_SCRCPY_SHOW_TOUCHES = "debug.scrcpy.show_touches"
    const val PREFERENCES_SCRCPY_READ_ONLY = "debug.scrcpy.read_only"
    const val PREFERENCES_SCRCPY_NO_AUDIO = "debug.scrcpy.no_audio"
    const val PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE = "debug.scrcpy.power_off_on_close"
    const val PREFERENCES_SCRCPY_WINDOW_TITLE = "debug.scrcpy.window_title"
    const val PREFERENCES_SCRCPY_EXTRA_ARGS = "debug.scrcpy.extra_args"

    const val PREFERENCES_BROADCAST_PROFILES = "debug.broadcast.profiles"
    const val PREFERENCES_BROADCAST_LAST_ACTION = "debug.broadcast.last_action"
    const val PREFERENCES_BROADCAST_RECEIVE_FILTER = "debug.broadcast.receive_filter"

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
     * 首页与应用页左右分栏比例（左侧占比）
     */
    const val PREFERENCES_HOME_SPLIT_RATIO = "layout.home.split_ratio"
    const val PREFERENCES_APP_SPLIT_RATIO = "layout.app.split_ratio"
    const val PREFERENCES_UI_HIERARCHY_SPLIT_RATIO = "layout.ui_hierarchy.split_ratio"
    const val PREFERENCES_UI_HIERARCHY_LEFT_VERTICAL_SPLIT_RATIO =
        "layout.ui_hierarchy.left_vertical_split_ratio"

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

    /** 读取文件页视图模式，未配置或无效时回退为 List */
    fun getFileViewMode(): FileViewMode =
        FileViewMode.fromPreference(get(PREFERENCES_FILE_VIEW_MODE, FileViewMode.List.name))

    /** 持久化文件页视图模式 */
    fun setFileViewMode(mode: FileViewMode) {
        set(PREFERENCES_FILE_VIEW_MODE, mode.name)
    }

    /** 读取图标视图缩放比例并限制在合法区间内 */
    fun getFileGridIconScale(): Float =
        clampGridZoom(get(PREFERENCES_FILE_GRID_ICON_SCALE, GRID_ZOOM_DEFAULT))

    /** 持久化图标视图缩放比例并限制在合法区间内 */
    fun setFileGridIconScale(scale: Float) {
        set(PREFERENCES_FILE_GRID_ICON_SCALE, clampGridZoom(scale))
    }
}
