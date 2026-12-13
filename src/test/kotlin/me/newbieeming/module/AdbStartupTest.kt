package me.newbieeming.module

import me.newbieeming.model.Environment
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
}
