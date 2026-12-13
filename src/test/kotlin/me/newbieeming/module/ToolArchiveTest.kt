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
}
