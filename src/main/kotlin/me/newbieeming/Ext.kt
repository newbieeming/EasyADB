package me.newbieeming

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import me.newbieeming.model.DialogState
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CUSTOMER_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCREENSHOT_SAVE_ENABLED
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCREENSHOT_SAVE_PATH
import java.io.File

const val nodeName = ".easyAdb"

/**
 * 文件分隔符
 */
const val FILE_SPLIT = "/"

/**
 * 当前程序存储目录
 */
val appStorageAbsolutePath: String =
    File(System.getProperty("user.home"), nodeName).absolutePath

/**
 * 用户自定义adb文件路径
 */
val customerAdbAbsolutePath: String
    get() = PreferencesUtil.get(PREFERENCES_CUSTOMER_ADB_PATH, "")

/**
 * 截图默认保存目录
 */
val defaultScreenshotSavePath: String
    get() = File(System.getProperty("user.home"), "Desktop").absolutePath

/**
 * 截图保存目录
 */
val screenshotSaveAbsolutePath: String
    get() = PreferencesUtil.get(PREFERENCES_SCREENSHOT_SAVE_PATH, defaultScreenshotSavePath)

/**
 * 截图保存开关
 */
val screenshotSaveEnabled: Boolean
    get() = PreferencesUtil.get(PREFERENCES_SCREENSHOT_SAVE_ENABLED, false)

// 创建LocalSnackbarHostState，类似于LocalContext.current的使用方式
val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState> {
    error("No SnackbarHostState provided")
}

// 添加全局弹窗状态
val LocalDialogState = staticCompositionLocalOf<MutableState<DialogState>> {
    error("No DialogState provided")
}

// 窗口前台活跃状态（非隐藏且非最小化）
val LocalWindowActive = staticCompositionLocalOf { true }
