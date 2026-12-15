package me.newbieeming.module

import io.github.vinceglb.filekit.FileKit
import me.newbieeming.appStorageAbsolutePath
import me.newbieeming.model.Environment
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_ADB_SOURCE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CUSTOMER_ADB_PATH
import org.jetbrains.skiko.hostOs
import java.io.File

object InitModule {
    fun init() {
        migrateLegacyAdbPreferences(File(appStorageAbsolutePath))
        AdbConfiguration.initialize()
        FileKit.init("EasyADB")
    }
}

internal fun migrateLegacyAdbPreferences(appDirectory: File) {
    val customPath = PreferencesUtil.get(PREFERENCES_CUSTOMER_ADB_PATH, "")
    if (customPath.isNotEmpty() && migrateAdbPath(customPath, appDirectory) == Environment.SYSTEM_ADB) {
        PreferencesUtil.set(PREFERENCES_CUSTOMER_ADB_PATH, "")
    }

    if (PreferencesUtil.get(PREFERENCES_ADB_SOURCE, "").isBlank()) {
        val savedPath = PreferencesUtil.get(PREFERENCES_ADB_PATH, Environment.SYSTEM_ADB)
        val migrated = migrateAdbPath(savedPath, appDirectory)
        if (migrated != savedPath) PreferencesUtil.set(PREFERENCES_ADB_PATH, migrated)

        val env = Environment.fromPreference(migrated)
        PreferencesUtil.set(PREFERENCES_ADB_SOURCE, env.name)
        if (env == Environment.Custom && PreferencesUtil.get(PREFERENCES_CUSTOMER_ADB_PATH, "").isBlank()) {
            PreferencesUtil.set(PREFERENCES_CUSTOMER_ADB_PATH, migrated)
        }
    }
}

internal fun migrateAdbPath(savedPath: String, appDirectory: File): String {
    val path = savedPath.trim().removeSurrounding("\"")
    val executableName = if (hostOs.isWindows) "adb.exe" else "adb"
    val oldBundledAdb = File(appDirectory, executableName).absoluteFile.normalize()
    return if (path.isBlank() || path.equals(Environment.SYSTEM_ADB, ignoreCase = true) ||
        path.equals(executableName, ignoreCase = true) ||
        File(path).absoluteFile.normalize() == oldBundledAdb
    ) Environment.SYSTEM_ADB else path
}
