package me.newbieeming.ddmlib

import com.android.ddmlib.FileListingService
import com.android.ddmlib.IDevice
import com.android.ddmlib.SyncService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import org.jetbrains.skiko.hostOs
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdbTransferTest {
    @Test
    fun installOptionsPrecedeTheApkPath() {
        val path = "saved builds/example.apk"
        assertEquals(listOf("install", "-r", path), ApkInstallOptions().arguments(path))
        assertEquals(listOf("install", "-r", "-d", path), ApkInstallOptions(allowDowngrade = true).arguments(path))
        assertEquals(listOf("install", "-R", path), ApkInstallOptions(replaceExisting = false).arguments(path))
        assertEquals(listOf("install", "-r", "-t", path), ApkInstallOptions(allowTestApks = true).arguments(path))
        assertEquals(listOf("install", "-r", "-g", path), ApkInstallOptions(grantRuntimePermissions = true).arguments(path))
        assertEquals(
            listOf("install", "-r", "-d", "-t", "-g", path),
            ApkInstallOptions(allowDowngrade = true, allowTestApks = true, grantRuntimePermissions = true).arguments(path)
        )
    }

    @Test
    fun cancellationStopsAnAdbProcessThatIsNotWritingOutput() = runBlocking<Unit> {
        val directory = Files.createTempDirectory("easyadb-process-test")
        val source = directory.resolve("SilentProcess.java")
        val pidFile = directory.resolve("pid")
        try {
            Files.writeString(source, """
                import java.nio.file.*;
                class SilentProcess {
                    public static void main(String[] args) throws Exception {
                        Files.writeString(Path.of(args[0]), Long.toString(ProcessHandle.current().pid()));
                        Thread.sleep(30000);
                    }
                }
            """.trimIndent())
            val executable = if (hostOs.isWindows) "java.exe" else "java"
            val command = listOf(Path.of(System.getProperty("java.home"), "bin", executable).toString(),
                source.toString(), pidFile.toString())
            val operation = launch {
                runInterruptible(Dispatchers.IO) { AdbTransfer.executeAdb(command) }
            }
            val pid = withTimeout(10_000) {
                var current = readPid(pidFile)
                while (current == null) {
                    delay(20)
                    current = readPid(pidFile)
                }
                current
            }
            withTimeout(5_000) {
                operation.cancelAndJoin()
                while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) delay(20)
            }
            assertTrue(operation.isCancelled)
        } finally {
            Files.deleteIfExists(pidFile)
            Files.deleteIfExists(source)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun cancellingAnUploadInterruptsTheCurrentTransferAndSkipsRemainingFiles() = runBlocking<Unit> {
        val first = Files.createTempFile("easyadb-cancel-first", ".txt")
        val second = Files.createTempFile("easyadb-cancel-second", ".txt")
        try {
            val started = CompletableDeferred<Unit>()
            val interrupted = CompletableDeferred<Unit>()
            val device = deviceWithSync { target ->
                object : SyncService(InetSocketAddress(0), target) {
                    override fun pushFile(local: String, remote: String, monitor: ISyncProgressMonitor) {
                        assertEquals(first.toString(), local)
                        started.complete(Unit)
                        try {
                            Thread.sleep(30_000)
                        } catch (exception: InterruptedException) {
                            interrupted.complete(Unit)
                            throw exception
                        }
                    }
                }
            }
            val upload = launch {
                AdbTransfer.upload(device, "unused-in-test", listOf(first.toString(), second.toString()), "/sdcard") {}
            }
            withTimeout(5_000) {
                started.await()
                upload.cancelAndJoin()
                interrupted.await()
            }
            assertTrue(upload.isCancelled)
        } finally {
            Files.deleteIfExists(first)
            Files.deleteIfExists(second)
        }
    }

    @Test
    fun uploadReportsRealBytesForTheSelectedDevice() = runBlocking<Unit> {
        val directory = Files.createTempDirectory("easyadb-upload-test")
        val source = directory.resolve("team photos.txt")
        try {
            Files.writeString(source, "abcdef")
            val progress = mutableListOf<AdbTransferProgress>()
            val device = deviceWithSync { target ->
                object : SyncService(InetSocketAddress(0), target) {
                    override fun pushFile(local: String, remote: String, monitor: ISyncProgressMonitor) {
                        assertEquals(source.toString(), local)
                        assertEquals("/sdcard/team photos.txt", remote)
                        monitor.start(6)
                        monitor.advance(2)
                        monitor.advance(4)
                        monitor.stop()
                    }
                }
            }
            AdbTransfer.upload(device, "unused-in-test", listOf(source.toString()), "/sdcard", progress::add)
            assertTrue(progress.any { it.bytesTransferred == 2L && it.totalBytes == 6L })
            assertEquals(6L, progress.last().bytesTransferred)
            assertEquals(1, progress.last().itemCount)
        } finally {
            Files.deleteIfExists(source)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun unsuccessfulDownloadKeepsTheExistingLocalFile() = runBlocking<Unit> {
        val directory = Files.createTempDirectory("easyadb-download-test")
        val local = directory.resolve("report.txt")
        try {
            Files.writeString(local, "original")
            val device = deviceWithSync { target ->
                object : SyncService(InetSocketAddress(0), target) {
                    override fun pullFile(remote: String, destination: String, monitor: ISyncProgressMonitor) {
                        assertEquals("/sdcard/report.txt", remote)
                        Files.writeString(Path.of(destination), "part")
                        throw IOException("Device disconnected")
                    }
                }
            }
            val failure = assertFailsWith<IOException> {
                AdbTransfer.download(
                    device, "unused-in-test",
                    listOf(DeviceFileEntry("report.txt", "/sdcard/report.txt", "-rw-r--r--", "8",
                        "2026-12-13", "01:00", FileListingService.TYPE_FILE)),
                    directory.toString()
                ) {}
            }

            assertTrue(failure.message.orEmpty().contains("Device disconnected"))
            assertEquals("original", Files.readString(local))
            Files.list(directory).use { assertEquals(1L, it.count()) }
        } finally {
            Files.deleteIfExists(local)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun disconnectPassesExactArgsAndSucceedsForTcpWirelessSerial() = runBlocking<Unit> {
        val serial = "192.168.1.42:5555"
        withFakeAdb(output = "disconnected $serial") { executable, argsFile ->
            AdbTransfer.disconnect(executable.toString(), serial)
            assertEquals(listOf("disconnect", serial), Files.readAllLines(argsFile))
        }
    }

    @Test
    fun disconnectAcceptsMdnsTlsWirelessSerial() = runBlocking<Unit> {
        val serial = "adb-ABC123._adb-tls-connect._tcp"
        withFakeAdb(output = "disconnected $serial") { executable, argsFile ->
            AdbTransfer.disconnect(executable.toString(), serial)
            assertEquals(listOf("disconnect", serial), Files.readAllLines(argsFile))
        }
    }

    @Test
    fun disconnectRejectsNonWirelessUsbSerialWithoutSpawningAdb() = runBlocking<Unit> {
        withFakeAdb(output = "disconnected ABC123") { executable, argsFile ->
            assertFailsWith<IllegalArgumentException> {
                AdbTransfer.disconnect(executable.toString(), "ABC123")
            }
            assertFalse(Files.exists(argsFile))
        }
    }

    @Test
    fun disconnectThrowsIOExceptionOnErrorOrUnexpectedOutput() = runBlocking<Unit> {
        val serial = "192.168.1.99:5555"
        val errorOutput = "error: no such device '$serial'"

        withFakeAdb(output = errorOutput, exitCode = 0) { executable, argsFile ->
            val failure = assertFailsWith<IOException> {
                AdbTransfer.disconnect(executable.toString(), serial)
            }
            assertEquals(errorOutput, failure.message)
            assertEquals(listOf("disconnect", serial), Files.readAllLines(argsFile))
        }

        withFakeAdb(output = "", exitCode = 0) { executable, argsFile ->
            val failure = assertFailsWith<IOException> {
                AdbTransfer.disconnect(executable.toString(), serial)
            }
            assertEquals("ADB did not confirm the disconnect", failure.message)
            assertEquals(listOf("disconnect", serial), Files.readAllLines(argsFile))
        }

        withFakeAdb(output = errorOutput, exitCode = 1) { executable, argsFile ->
            val failure = assertFailsWith<IOException> {
                AdbTransfer.disconnect(executable.toString(), serial)
            }
            assertEquals(errorOutput, failure.message)
            assertEquals(listOf("disconnect", serial), Files.readAllLines(argsFile))
        }
    }

    private suspend fun withFakeAdb(
        output: String,
        exitCode: Int = 0,
        block: suspend (executable: Path, argsFile: Path) -> Unit
    ) {
        val directory = Files.createTempDirectory("easyadb-disconnect-test")
        try {
            val argsFile = directory.resolve("args.txt")
            val script = if (hostOs.isWindows) {
                val outputFile = directory.resolve("output.txt")
                Files.writeString(outputFile, output)
                directory.resolve("fake-adb.cmd").also {
                    Files.writeString(
                        it,
                        listOf(
                            "@echo off",
                            ":loop",
                            "if \"%~1\"==\"\" goto done",
                            "echo %~1>>\"$argsFile\"",
                            "shift",
                            "goto loop",
                            ":done",
                            "type \"$outputFile\"",
                            "exit /b $exitCode"
                        ).joinToString("\r\n")
                    )
                }
            } else {
                directory.resolve("fake-adb.sh").also {
                    Files.writeString(
                        it,
                        """
                        #!/bin/sh
                        for arg in "${'$'}@"; do
                          printf '%s\n' "${'$'}arg" >> ${shQuote(argsFile.toString())}
                        done
                        printf '%s\n' ${shQuote(output)}
                        exit $exitCode
                        """.trimIndent() + "\n"
                    )
                    assertTrue(it.toFile().setExecutable(true))
                }
            }
            block(script, argsFile)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun shQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    private fun deviceWithSync(create: (IDevice) -> SyncService): IDevice = Proxy.newProxyInstance(
        IDevice::class.java.classLoader,
        arrayOf(IDevice::class.java)
    ) { device, method, _ ->
        when (method.name) {
            "getSyncService" -> create(device as IDevice)
            else -> error("Unexpected device call: ${method.name}")
        }
    } as IDevice

    private fun readPid(path: Path): Long? = if (Files.exists(path)) Files.readString(path).toLongOrNull() else null
}
