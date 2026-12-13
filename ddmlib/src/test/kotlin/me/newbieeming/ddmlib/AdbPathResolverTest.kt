package me.newbieeming.ddmlib

import org.jetbrains.skiko.hostOs
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AdbPathResolverTest {
    @Test
    fun systemChecksPathBeforeSdkAndReturnsNullWhenMissing() {
        val home = Files.createTempDirectory("easyadb-resolve-test").toFile()
        val pathDirectory = File(home, "command line tools")
        val sdk = File(home, "android sdk")
        val platformTools = File(sdk, "platform-tools")
        val executableName = if (hostOs.isWindows) "adb.exe" else "adb"
        val pathAdb = File(pathDirectory, executableName)
        val sdkAdb = File(platformTools, executableName)
        try {
            pathDirectory.mkdirs()
            platformTools.mkdirs()
            pathAdb.createNewFile()
            sdkAdb.createNewFile()
            if (!hostOs.isWindows) {
                pathAdb.setExecutable(true)
                sdkAdb.setExecutable(true)
            }
            val environment = mapOf("PATH" to "\"$pathDirectory\"", "ANDROID_HOME" to sdk.path)
            assertEquals(pathAdb.path, AdbPathResolver.resolveAdbPath("adb", environment::get, home))
            val sdkOnly = environment - "PATH"
            assertEquals(sdkAdb.path, AdbPathResolver.resolveAdbPath("adb", sdkOnly::get, home))
            assertEquals(
                pathAdb.path,
                AdbPathResolver.resolveConfiguredAdb("adb", pathAdb.path, { error("Environment was scanned") }, home)
            )
            assertEquals(
                sdkAdb.path,
                AdbPathResolver.resolveConfiguredAdb("adb", File(home, executableName).path, sdkOnly::get, home)
            )
            assertEquals(pathAdb.path, AdbPathResolver.resolveAdbPath("\"${pathAdb.path}\"", { null }, home))
            assertNull(AdbPathResolver.resolveAdbPath(File(home, executableName).absolutePath, environment::get, home))
            assertNull(AdbPathResolver.resolveAdbPath("adb", { null }, home))
        } finally {
            for (file in listOf(pathAdb, sdkAdb, pathDirectory, platformTools, sdk, home)) {
                Files.deleteIfExists(file.toPath())
            }
        }
    }
}
