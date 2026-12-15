package me.newbieeming.ddmlib

import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs
import java.io.File
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdbPathResolverTest {
    @Test
    fun systemChecksPathBeforeSdkAndPackageManagersAndUsesCacheOnlyAsFallback() {
        val root = createTempDirectory("easyadb-resolve-test-")
        val home = root.toFile()
        val pathDirectory = root.resolve("command line tools")
        val sdk = root.resolve("android sdk")
        val platformTools = sdk.resolve("platform-tools")
        val brewCellar = root.resolve("cellar/android-platform-tools/35.0.2")
        val brewBin = root.resolve("homebrew-bin")
        val executableName = if (hostOs.isWindows) "adb.exe" else "adb"
        val pathAdb = pathDirectory.resolve(executableName)
        val sdkAdb = platformTools.resolve(executableName)
        val cellarAdb = brewCellar.resolve(executableName)
        val otherTool = root.resolve("not-adb")
        try {
            Files.createDirectories(pathDirectory)
            Files.createDirectories(platformTools)
            Files.createDirectories(brewCellar)
            Files.createDirectories(brewBin)
            Files.writeString(pathAdb, "path-adb")
            Files.writeString(sdkAdb, "sdk-adb")
            Files.writeString(cellarAdb, "brew-adb")
            Files.writeString(otherTool, "not-adb")
            if (!hostOs.isWindows) {
                pathAdb.toFile().setExecutable(true)
                sdkAdb.toFile().setExecutable(true)
                cellarAdb.toFile().setExecutable(true)
                otherTool.toFile().setExecutable(true)
            }
            val brewSymlink = if (!hostOs.isWindows) {
                Files.createSymbolicLink(brewBin.resolve(executableName), cellarAdb)
            } else {
                Files.writeString(brewBin.resolve(executableName), "brew-adb")
            }

            val environment = mapOf("PATH" to "\"$pathDirectory\"", "ANDROID_HOME" to sdk.toString())
            assertEquals(
                pathAdb.toRealPath().toString(),
                AdbPathResolver.resolveAdbPath("adb", environment::get, home, hostOs, listOf(brewBin))
            )

            val sdkOnly = environment - "PATH"
            assertEquals(
                sdkAdb.toRealPath().toString(),
                AdbPathResolver.resolveAdbPath("adb", sdkOnly::get, home, hostOs, listOf(brewBin))
            )

            // Falls back to package manager dirs when PATH and ANDROID_HOME are absent (GUI launch)
            assertEquals(
                brewSymlink.toRealPath().toString(),
                AdbPathResolver.resolveAdbPath("adb", { null }, home, hostOs, listOf(brewBin))
            )

            // Live environment change takes priority over a stale cached system path
            assertEquals(
                pathAdb.toRealPath().toString(),
                AdbPathResolver.resolveConfiguredAdb("adb", sdkAdb.toString(), environment::get, home, hostOs, emptyList())
            )

            // Cached system path is only used as fallback when live scan finds nothing
            assertEquals(
                sdkAdb.toRealPath().toString(),
                AdbPathResolver.resolveConfiguredAdb("adb", sdkAdb.toString(), { null }, home, hostOs, emptyList())
            )

            // Explicit path resolves quotes and symlinks, while blank or non-adb files return null
            assertEquals(
                pathAdb.toRealPath().toString(),
                AdbPathResolver.resolveAdbPath("\"$pathAdb\"", { null }, home, hostOs, emptyList())
            )
            assertNull(AdbPathResolver.resolveAdbPath("", environment::get, home, hostOs, emptyList()))
            assertNull(AdbPathResolver.resolveAdbPath(otherTool.toString(), environment::get, home, hostOs, emptyList()))
            assertNull(AdbPathResolver.resolveAdbPath(root.resolve(executableName).toString(), environment::get, home, hostOs, emptyList()))
            assertNull(AdbPathResolver.resolveAdbPath("adb", { null }, home, hostOs, emptyList()))

            val macDirs = AdbPathResolver.defaultSystemAdbDirs({ null }, root, OS.MacOS)
            assertTrue(macDirs.any { it.toString() == "/opt/homebrew/bin" })
            assertTrue(macDirs.any { it.toString().endsWith("Library/Android/sdk/platform-tools") })

            val winDirs = AdbPathResolver.defaultSystemAdbDirs(
                mapOf("LOCALAPPDATA" to root.resolve("Local").toString())::get,
                root,
                OS.Windows
            )
            assertTrue(winDirs.any { it.endsWith("scoop${File.separator}shims") || it.toString().endsWith("scoop/shims") })
            assertTrue(winDirs.any { it.toString().contains("WinGet") })
        } finally {
            home.deleteRecursively()
        }
    }
}
