package me.newbieeming.ddmlib

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class AdbTerminalTest {
    @Test
    fun concurrentOperationsKeepSeparateScripts() = runBlocking {
        val destination = Files.createTempDirectory("easyadb-terminal-test-").toFile()
        try {
            val (upload, install) = listOf(
                listOf("adb", "-s", "first-device", "push", "team photos.jpg", "/sdcard"),
                listOf("adb", "-s", "second-device", "install", "team build.apk")
            ).map { command ->
                async(Dispatchers.IO) {
                    AdbTerminal.prepare(listOf(command), destination, autoClose = true, closeDelaySeconds = 0).first
                }
            }.awaitAll()

            assertNotEquals(upload, install)
            assertContains(upload.readText(), "first-device")
            assertContains(install.readText(), "second-device")
            assertFalse(upload.readText().contains("team build.apk"))
            assertFalse(install.readText().contains("team photos.jpg"))
        } finally {
            destination.listFiles()?.forEach { it.delete() }
            destination.delete()
        }
    }
}
