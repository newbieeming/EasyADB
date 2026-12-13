package me.newbieeming.module

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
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
            assertEquals(selected, ManagedTools.installedPath(ManagedTool.Scrcpy))
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
