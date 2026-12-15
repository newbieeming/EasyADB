package me.newbieeming.module

import me.newbieeming.model.Environment
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_ADB_SOURCE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CUSTOMER_ADB_PATH
import org.jetbrains.skiko.hostOs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class AdbStartupTest {
    @Test
    fun migratesBundledPathAndPreservesCustomPath() {
        val executable = if (hostOs.isWindows) "adb.exe" else "adb"
        val appDirectory = File("old app storage").absoluteFile
        val bundledPath = File(appDirectory, executable).path
        val customPath = File(appDirectory, "platform-tools/$executable").path
        assertEquals(Environment.SYSTEM_ADB, migrateAdbPath("", appDirectory))
        assertEquals(Environment.SYSTEM_ADB, migrateAdbPath(bundledPath, appDirectory))
        assertEquals(customPath, migrateAdbPath(customPath, appDirectory))
    }

    @Test
    fun migratesLegacyAdbPreferencesToSourceKey() {
        val prevSource = PreferencesUtil.get(PREFERENCES_ADB_SOURCE, "")
        val prevPath = PreferencesUtil.get(PREFERENCES_ADB_PATH, "")
        val prevCustom = PreferencesUtil.get(PREFERENCES_CUSTOMER_ADB_PATH, "")
        val executable = if (hostOs.isWindows) "adb.exe" else "adb"
        val appDirectory = File("old app storage").absoluteFile
        val customPath = File(appDirectory, "platform-tools/$executable").path
        try {
            PreferencesUtil.set(PREFERENCES_ADB_SOURCE, "")
            PreferencesUtil.set(PREFERENCES_ADB_PATH, Environment.MANAGED_ADB)
            migrateLegacyAdbPreferences(appDirectory)
            assertEquals(Environment.Managed.name, PreferencesUtil.get(PREFERENCES_ADB_SOURCE, ""))

            PreferencesUtil.set(PREFERENCES_ADB_SOURCE, "")
            PreferencesUtil.set(PREFERENCES_ADB_PATH, customPath)
            PreferencesUtil.set(PREFERENCES_CUSTOMER_ADB_PATH, "")
            migrateLegacyAdbPreferences(appDirectory)
            assertEquals(Environment.Custom.name, PreferencesUtil.get(PREFERENCES_ADB_SOURCE, ""))
            assertEquals(customPath, PreferencesUtil.get(PREFERENCES_CUSTOMER_ADB_PATH, ""))
        } finally {
            PreferencesUtil.set(PREFERENCES_ADB_SOURCE, prevSource)
            PreferencesUtil.set(PREFERENCES_ADB_PATH, prevPath)
            PreferencesUtil.set(PREFERENCES_CUSTOMER_ADB_PATH, prevCustom)
        }
    }
}
