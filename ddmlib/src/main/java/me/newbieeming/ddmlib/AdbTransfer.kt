package me.newbieeming.ddmlib

import com.android.ddmlib.FileListingService
import com.android.ddmlib.IDevice
import com.android.ddmlib.SyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.jetbrains.skiko.hostOs
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

data class AdbTransferProgress(
    val filename: String,
    val item: Int,
    val itemCount: Int,
    val bytesTransferred: Long? = null,
    val totalBytes: Long? = null,
    val bytesPerSecond: Long? = null
)

data class ApkInstallOptions(
    val replaceExisting: Boolean = true,
    val allowDowngrade: Boolean = false,
    val allowTestApks: Boolean = false,
    val grantRuntimePermissions: Boolean = false
) {
    internal fun arguments(localApkPath: String): List<String> = buildList {
        add("install")
        add(if (replaceExisting) "-r" else "-R")
        if (allowDowngrade) add("-d")
        if (allowTestApks) add("-t")
        if (grantRuntimePermissions) add("-g")
        add(localApkPath)
    }
}

object AdbTransfer {
    private val windowsDeviceNames = Regex("(?i)(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]|CONIN\\$|CONOUT\\$)")

    suspend fun upload(
        device: IDevice,
        executable: String,
        files: List<String>,
        remoteDirectory: String,
        onProgress: (AdbTransferProgress) -> Unit
    ) {
        transferItems(files.map(::File), { it.name }, onProgress) { file, progress ->
            val destination = "${remoteDirectory.trimEnd('/')}/${file.name}"
            when {
                file.isFile && !Files.isSymbolicLink(file.toPath()) && syncSizeSupported(file.length()) -> {
                    sync(device, file.length(), progress) { service, monitor ->
                        service.pushFile(file.path, destination, monitor)
                    }
                }
                else -> execute(executable, device, listOf("push", file.path, destination))
            }
        }
    }

    suspend fun download(
        device: IDevice,
        executable: String,
        files: List<DeviceFileEntry>,
        localDirectory: String,
        onProgress: (AdbTransferProgress) -> Unit
    ) {
        val destinations = files.map { it to downloadFile(localDirectory, it.name) }
        transferItems(destinations, { it.first.name }, onProgress) { (entry, destination), progress ->
            val size = entry.size.toLongOrNull()
            when {
                entry.type == FileListingService.TYPE_FILE && size != null && syncSizeSupported(size) -> {
                    val temporary = Files.createTempFile(destination.toPath().parent, ".easyadb-", ".part")
                    try {
                        sync(device, size, progress) { service, monitor ->
                            service.pullFile(entry.absolutePath, temporary.toString(), monitor)
                        }
                        Files.move(temporary, destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        Unit
                    } finally {
                        Files.deleteIfExists(temporary)
                    }
                }
                else -> execute(executable, device, listOf("pull", entry.absolutePath, destination.path))
            }
        }
    }

    suspend fun install(
        device: IDevice, executable: String, localApkPath: String, options: ApkInstallOptions = ApkInstallOptions()
    ): String =
        runInterruptible(Dispatchers.IO) {
            execute(executable, device, options.arguments(localApkPath))
        }

    internal suspend fun pullFile(device: IDevice, remotePath: String, localFile: File) =
        runInterruptible(Dispatchers.IO) {
            sync(device, 0, { _, _ -> }) { service, monitor ->
                service.pullFile(remotePath, localFile.path, monitor)
            }
        }

    suspend fun version(executable: String): String = runInterruptible(Dispatchers.IO) {
        executeAdb(listOf(executable, "version"))
    }

    internal suspend fun tcpip(device: IDevice, executable: String, port: Int): String =
        runInterruptible(Dispatchers.IO) {
            require(port in 1..65535) { "Port must be between 1 and 65535" }
            execute(executable, device, listOf("tcpip", port.toString()))
        }

    internal suspend fun usb(device: IDevice, executable: String): String =
        runInterruptible(Dispatchers.IO) {
            execute(executable, device, listOf("usb"))
        }

    internal suspend fun disconnect(executable: String, serial: String) = runInterruptible(Dispatchers.IO) {
        require(isWirelessAdbSerial(serial)) { "A specific wireless ADB device is required" }
        val response = executeAdb(listOf(executable, "disconnect", serial))
        if (!response.startsWith("disconnected ", ignoreCase = true)) {
            throw IOException(response.ifBlank { "ADB did not confirm the disconnect" })
        }
    }

    internal suspend fun connect(executable: String, address: String): String = runInterruptible(Dispatchers.IO) {
        val target = normalizeWirelessAddress(address)
        val response = executeAdb(listOf(executable, "connect", target))
        if (!response.contains("connected to", ignoreCase = true)) {
            throw IOException(response.ifBlank { "ADB connect failed" })
        }
        response
    }

    internal suspend fun pair(executable: String, address: String, code: String): String = runInterruptible(Dispatchers.IO) {
        val target = address.trim()
        val pairingCode = code.trim()
        require(target.isNotEmpty()) { "Pairing address is required" }
        require(pairingCode.isNotEmpty()) { "Pairing code is required" }
        val response = executeAdb(listOf(executable, "pair", target, pairingCode))
        if (!response.contains("Successfully paired", ignoreCase = true)) {
            throw IOException(response.ifBlank { "ADB pair failed" })
        }
        response
    }

    internal suspend fun mdnsServices(executable: String): List<AdbMdnsService> = runInterruptible(Dispatchers.IO) {
        val output = runCatching { executeAdb(listOf(executable, "mdns", "services")) }.getOrNull() ?: return@runInterruptible emptyList()
        output.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("List of", ignoreCase = true) }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 3) AdbMdnsService(parts[0], parts[1], parts[2]) else null
            }
            .toList()
    }

    private fun normalizeWirelessAddress(address: String): String {
        val trimmed = address.trim()
        require(trimmed.isNotEmpty()) { "Device address is required" }
        return if (':' in trimmed) trimmed else "$trimmed:5555"
    }

    private suspend fun <T> transferItems(
        items: List<T>,
        filename: (T) -> String,
        onProgress: (AdbTransferProgress) -> Unit,
        transfer: (T, (Long, Long) -> Unit) -> Unit
    ) = runInterruptible(Dispatchers.IO) {
        val failures = mutableListOf<String>()
        for ((index, item) in items.withIndex()) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            val progress = AdbTransferProgress(filename(item), index + 1, items.size)
            onProgress(progress)
            val startedAt = System.nanoTime()
            try {
                transfer(item) { bytes, total ->
                    val seconds = (System.nanoTime() - startedAt) / 1_000_000_000.0
                    val speed = if (seconds >= 0.25 && bytes > 0) (bytes / seconds).toLong() else null
                    onProgress(progress.copy(
                        bytesTransferred = bytes, totalBytes = total.takeIf { it >= bytes }, bytesPerSecond = speed
                    ))
                }
            } catch (exception: Exception) {
                if (exception is InterruptedException || exception is CancellationException) throw exception
                failures.add("${progress.filename}: ${exception.message ?: exception.javaClass.simpleName}")
            }
        }
        if (failures.isNotEmpty()) throw IOException(failures.joinToString("\n"))
    }

    private fun sync(
        device: IDevice,
        totalBytes: Long,
        report: (Long, Long) -> Unit,
        transfer: (SyncService, SyncService.ISyncProgressMonitor) -> Unit
    ) {
        val service = device.syncService ?: throw IOException("ADB file sync is unavailable")
        service.use {
            transfer(it, TransferMonitor(totalBytes, report))
        }
    }

    private fun syncSizeSupported(size: Long) = size in 0..Int.MAX_VALUE.toLong()

    private fun execute(executable: String, device: IDevice, arguments: List<String>): String =
        executeAdb(listOf(executable, "-s", device.serialNumber) + arguments)

    internal fun executeAdb(arguments: List<String>): String {
        val process = ProcessBuilder(arguments).redirectErrorStream(true).start()
        try {
            process.outputStream.close()
            // Drain output concurrently so cancellation can interrupt waitFor while ADB is silent.
            val outputTask = FutureTask { process.inputStream.bufferedReader().use { it.readText() }.trim() }
            thread(isDaemon = true, name = "adb-output") { outputTask.run() }
            val exitCode = process.waitFor()
            val output = outputTask.get()
            if (exitCode != 0) throw IOException(output.ifEmpty { "ADB exited with code $exitCode" })
            return output
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private fun downloadFile(directory: String, name: String): File {
        require(name.isNotEmpty() && name != "." && name != ".." && '/' !in name) {
            "Invalid download filename"
        }
        if (hostOs.isWindows) {
            require(
                name.last() !in " ." && name.none { it < ' ' || it in "<>:\"/\\|?*" } &&
                    !windowsDeviceNames.matches(name.substringBefore('.').trimEnd())
            ) { "Windows does not support this filename: $name" }
        }
        return File(directory, name)
    }

    private class TransferMonitor(
        private val totalBytes: Long,
        private val report: (Long, Long) -> Unit
    ) : SyncService.ISyncProgressMonitor {
        private var transferred = 0L
        private var lastUpdate = 0L

        override fun start(totalWork: Int) {
            report(0, totalBytes)
        }

        override fun advance(work: Int) {
            transferred += work
            val now = System.nanoTime()
            if (now - lastUpdate >= 100_000_000L || transferred >= totalBytes) {
                report(transferred, totalBytes)
                lastUpdate = now
            }
        }

        override fun stop() {
            report(transferred, totalBytes)
        }

        override fun isCanceled() = Thread.currentThread().isInterrupted

        override fun startSubTask(name: String) = Unit
    }
}

data class AdbMdnsService(
    val instance: String,
    val serviceType: String,
    val address: String
)
