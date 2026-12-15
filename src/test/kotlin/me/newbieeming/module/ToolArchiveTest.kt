package me.newbieeming.module

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.jetbrains.skiko.OS
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ToolArchiveTest {
    @Test
    fun extractsPlatformToolsZipAndRejectsPathsOutsideTheDestination() {
        val root = createTempDirectory("easyadb-tool-zip-")
        try {
            val archive = root.resolve("download.zip")
            val destination = Files.createDirectory(root.resolve("contents"))
            ZipOutputStream(Files.newOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("platform-tools/adb"))
                zip.write("executable".toByteArray())
                zip.closeEntry()
            }
            extractToolArchive(archive, destination, isZip = true)
            assertEquals("executable", Files.readString(destination.resolve("platform-tools/adb")))

            ZipOutputStream(Files.newOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("../outside"))
                zip.write(1)
                zip.closeEntry()
            }
            assertFailsWith<IOException> { extractToolArchive(archive, destination, isZip = true) }
            assertFalse(Files.exists(root.resolve("outside")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun extractsScrcpyTarWithoutClosingTheStreamBetweenFiles() {
        val root = createTempDirectory("easyadb-tool-tar-")
        try {
            val archive = root.resolve("download.tar.gz")
            TarArchiveOutputStream(GZIPOutputStream(Files.newOutputStream(archive))).use { tar ->
                for (name in listOf("scrcpy", "scrcpy-server")) {
                    val bytes = name.toByteArray()
                    val entry = TarArchiveEntry("scrcpy-linux/$name").apply { size = bytes.size.toLong() }
                    tar.putArchiveEntry(entry)
                    tar.write(bytes)
                    tar.closeArchiveEntry()
                }
            }
            val destination = Files.createDirectory(root.resolve("contents"))
            extractToolArchive(archive, destination, isZip = false)
            assertEquals("scrcpy", Files.readString(destination.resolve("scrcpy-linux/scrcpy")))
            assertEquals("scrcpy-server", Files.readString(destination.resolve("scrcpy-linux/scrcpy-server")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun installsSingleTopDirectoryDirectlyUnderToolsRootAndReplacesExisting() {
        val root = createTempDirectory("easyadb-tool-install-")
        try {
            val toolsRoot = Files.createDirectory(root.resolve("tools"))
            val existing = Files.createDirectories(toolsRoot.resolve("scrcpy-win64-v5.0.1"))
            Files.writeString(existing.resolve("old.txt"), "stale")

            val staging = Files.createDirectory(toolsRoot.resolve(".incoming-test"))
            val payload = Files.createDirectory(staging.resolve("contents"))
            val extractedDir = Files.createDirectory(payload.resolve("scrcpy-win64-v5.0.1"))
            val executable = Files.writeString(extractedDir.resolve("scrcpy.exe"), "new-scrcpy")

            val installed = installExtractedTool(
                payload = payload,
                toolsRoot = toolsRoot,
                fallbackFolder = "scrcpy",
                executable = executable,
                staging = staging
            )

            assertEquals(toolsRoot.resolve("scrcpy-win64-v5.0.1/scrcpy.exe"), installed)
            assertEquals("new-scrcpy", Files.readString(installed))
            assertFalse(Files.exists(toolsRoot.resolve("scrcpy-win64-v5.0.1/old.txt")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun fallsBackToToolFolderWhenArchiveHasNoSingleTopDirectory() {
        val root = createTempDirectory("easyadb-tool-flat-")
        try {
            val toolsRoot = Files.createDirectory(root.resolve("tools"))
            val staging = Files.createDirectory(toolsRoot.resolve(".incoming-test"))
            val payload = Files.createDirectory(staging.resolve("contents"))
            val executable = Files.writeString(payload.resolve("adb"), "adb-bin")
            Files.writeString(payload.resolve("NOTICE.txt"), "notice")

            val installed = installExtractedTool(
                payload = payload,
                toolsRoot = toolsRoot,
                fallbackFolder = "platform-tools",
                executable = executable,
                staging = staging
            )

            assertEquals(toolsRoot.resolve("platform-tools/adb"), installed)
            assertEquals("adb-bin", Files.readString(installed))
            assertEquals("notice", Files.readString(toolsRoot.resolve("platform-tools/NOTICE.txt")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun selectsLocalFolderContainingScrcpyExecutable() {
        val root = createTempDirectory("easyadb-tool-local-")
        val prevSource = me.newbieeming.util.PreferencesUtil.get(
            me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_SOURCE,
            ""
        )
        val prevManaged = me.newbieeming.util.PreferencesUtil.get(ManagedTool.Scrcpy.preferenceKey, "")
        val prevCustom = me.newbieeming.util.PreferencesUtil.get(
            me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_CUSTOM_PATH,
            ""
        )
        try {
            val emptyDir = Files.createDirectory(root.resolve("empty"))
            assertFailsWith<IOException> {
                ManagedTools.selectLocalFolder(ManagedTool.Scrcpy, emptyDir)
            }

            val scrcpyDir = Files.createDirectory(root.resolve("scrcpy-local"))
            val executable = Files.writeString(scrcpyDir.resolve(ManagedTool.Scrcpy.executableName), "scrcpy-bin")
            executable.toFile().setExecutable(true)

            val selected = ManagedTools.selectLocalFolder(ManagedTool.Scrcpy, scrcpyDir)
            assertEquals(executable.toRealPath().toString(), selected)
            assertEquals(me.newbieeming.model.Environment.Custom, ManagedTools.scrcpyEnvironment())
            assertEquals(selected, ManagedTools.installedPath(ManagedTool.Scrcpy))

            // Switching back to System does not erase the saved custom path
            ManagedTools.selectScrcpyEnvironment(me.newbieeming.model.Environment.System)
            assertEquals(selected, ManagedTools.scrcpyCustomPath())
            ManagedTools.selectScrcpyEnvironment(me.newbieeming.model.Environment.Custom)
            assertEquals(selected, ManagedTools.installedPath(ManagedTool.Scrcpy))
        } finally {
            me.newbieeming.util.PreferencesUtil.set(
                me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_SOURCE,
                prevSource
            )
            me.newbieeming.util.PreferencesUtil.set(ManagedTool.Scrcpy.preferenceKey, prevManaged)
            me.newbieeming.util.PreferencesUtil.set(
                me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_CUSTOM_PATH,
                prevCustom
            )
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun resolvesSystemScrcpyFromPathAndKnownPackageManagerDirs() {
        val root = createTempDirectory("easyadb-scrcpy-auto-")
        try {
            val pathDir = Files.createDirectory(root.resolve("path-bin"))
            val brewCellar = Files.createDirectories(root.resolve("cellar/scrcpy/3.1/bin"))
            val brewBin = Files.createDirectory(root.resolve("homebrew-bin"))
            val cellarTarget = Files.writeString(brewCellar.resolve("scrcpy"), "cellar-scrcpy")
            cellarTarget.toFile().setExecutable(true)
            val brewSymlink = Files.createSymbolicLink(brewBin.resolve("scrcpy"), cellarTarget)

            // Prefers PATH when available
            val pathExe = Files.writeString(pathDir.resolve("scrcpy"), "path-scrcpy")
            pathExe.toFile().setExecutable(true)
            assertEquals(
                pathExe.toRealPath().toString(),
                ManagedTools.resolveSystemToolPath(
                    tool = ManagedTool.Scrcpy,
                    getEnvironment = mapOf("PATH" to pathDir.toString())::get,
                    homeDirectory = root,
                    os = OS.MacOS,
                    extraSearchDirs = listOf(brewBin)
                )
            )

            // Falls back to Homebrew symlink directory when PATH is minimal/empty (GUI app launch)
            assertEquals(
                brewSymlink.toRealPath().toString(),
                ManagedTools.resolveSystemToolPath(
                    tool = ManagedTool.Scrcpy,
                    getEnvironment = { null },
                    homeDirectory = root,
                    os = OS.MacOS,
                    extraSearchDirs = listOf(brewBin)
                )
            )

            // Default search dirs include Homebrew on macOS and Scoop/WinGet on Windows
            val macDirs = ManagedTools.defaultSystemSearchDirs(ManagedTool.Scrcpy, { null }, root, OS.MacOS)
            assertTrue(macDirs.any { it.toString() == "/opt/homebrew/bin" })
            assertTrue(macDirs.any { it.toString() == "/usr/local/bin" })

            val winDirs = ManagedTools.defaultSystemSearchDirs(
                ManagedTool.Scrcpy,
                mapOf("LOCALAPPDATA" to root.resolve("Local").toString())::get,
                root,
                OS.Windows
            )
            assertTrue(winDirs.any { it.endsWith("scoop${File.separator}shims") || it.toString().endsWith("scoop/shims") })
            assertTrue(winDirs.any { it.toString().contains("WinGet") })

            assertNull(
                ManagedTools.resolveSystemToolPath(
                    tool = ManagedTool.Scrcpy,
                    getEnvironment = { null },
                    homeDirectory = root,
                    os = OS.MacOS,
                    extraSearchDirs = listOf(root.resolve("nonexistent"))
                )
            )
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
