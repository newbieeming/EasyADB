package me.newbieeming.ddmlib

import com.android.ddmlib.FileListingService
import com.android.ddmlib.IDevice
import com.android.ddmlib.IShellOutputReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class SuFlavor(val displayName: String) {
    AospZero("su 0"),
    DashC("su -c")
}

enum class FilePrivilegeMode {
    Shell,
    Su,
    AdbRoot
}

data class DevicePrivilegeStatus(
    val uid: Int?,
    val isAdbRoot: Boolean,
    val debuggable: Boolean,
    val buildType: String,
    val suPath: String?,
    val suFlavor: SuFlavor?
) {
    val canRestartAdbRoot: Boolean get() = !isAdbRoot && debuggable
    val canUseSu: Boolean get() = !isAdbRoot && suFlavor != null
}

object DeviceRootAccess {
    private const val SHELL_TIMEOUT_MS = 10_000L
    private const val PROBE_TIMEOUT_MS = 6_000L
    private const val TRANSFER_OP_TIMEOUT_MS = 60_000L
    private const val STAGE_PARENT = "/data/local/tmp"

    private val permissionDeniedPatterns = listOf(
        "permission denied",
        "operation not permitted",
        "eacces",
        "eperm"
    )

    fun isPermissionDeniedError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return permissionDeniedPatterns.any { it in lower }
    }

    internal fun wrapSuCommand(command: String, flavor: SuFlavor): String = when (flavor) {
        SuFlavor.AospZero -> "su 0 sh -c ${quoteShellArgument(command)}"
        SuFlavor.DashC -> "su -c ${quoteShellArgument(command)}"
    }

    internal fun parsePrivilegeProbe(output: String): DevicePrivilegeStatus {
        val values = mutableMapOf<String, String>()
        for (line in output.lineSequence()) {
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            values[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
        }
        val uid = values["uid"]?.toIntOrNull()
        val isAdbRoot = uid == 0
        val debuggable = values["debuggable"] == "1"
        val buildType = values["buildType"].orEmpty()
        val suPath = values["suPath"]?.takeIf { it.isNotEmpty() }
        val suFlavor = when {
            isAdbRoot || suPath == null -> null
            values["suZeroUid"] == "0" -> SuFlavor.AospZero
            values["suDashCUid"] == "0" -> SuFlavor.DashC
            else -> null
        }
        return DevicePrivilegeStatus(
            uid = uid,
            isAdbRoot = isAdbRoot,
            debuggable = debuggable,
            buildType = buildType,
            suPath = suPath,
            suFlavor = suFlavor
        )
    }

    internal fun parseRestartAdbRootOutput(output: String): Boolean {
        val trimmed = output.trim()
        if (trimmed.contains("cannot run as root", ignoreCase = true)) {
            throw IOException(trimmed)
        }
        return trimmed.contains("already running as root", ignoreCase = true)
    }

    suspend fun probePrivilegeStatus(device: IDevice): DevicePrivilegeStatus =
        runInterruptible(Dispatchers.IO) {
            val script = """
                uid=${'$'}(id -u 2>/dev/null)
                printf 'uid=%s\n' "${'$'}uid"
                printf 'debuggable=%s\n' "${'$'}(getprop ro.debuggable 2>/dev/null)"
                printf 'buildType=%s\n' "${'$'}(getprop ro.build.type 2>/dev/null)"
                suPath=${'$'}(command -v su 2>/dev/null)
                if [ -z "${'$'}suPath" ]; then
                    for candidate in /system/xbin/su /system/bin/su /sbin/su /vendor/bin/su; do
                        if [ -x "${'$'}candidate" ]; then
                            suPath="${'$'}candidate"
                            break
                        fi
                    done
                fi
                printf 'suPath=%s\n' "${'$'}suPath"
                if [ "${'$'}uid" != "0" ] && [ -n "${'$'}suPath" ]; then
                    suZeroUid=${'$'}(su 0 id -u 2>/dev/null | tr -d '\r')
                    printf 'suZeroUid=%s\n' "${'$'}suZeroUid"
                    if [ "${'$'}suZeroUid" != "0" ]; then
                        suDashCUid=${'$'}(su -c 'id -u' 2>/dev/null | tr -d '\r')
                        printf 'suDashCUid=%s\n' "${'$'}suDashCUid"
                    fi
                fi
            """.trimIndent()
            val output = collectShellOutput(device, script, PROBE_TIMEOUT_MS)
            parsePrivilegeProbe(output)
        }

    /**
     * 执行 `adb root`。返回 true 表示 adbd 已经是 root（无需等待重启），false 表示正在重启 adbd。
     */
    suspend fun restartAdbAsRoot(device: IDevice, executable: String): Boolean =
        runInterruptible(Dispatchers.IO) {
            val output = AdbTransfer.executeAdb(listOf(executable, "-s", device.serialNumber, "root"))
            parseRestartAdbRootOutput(output)
        }

    suspend fun ls(
        device: IDevice,
        parentPath: String,
        suFlavor: SuFlavor? = null
    ): List<DeviceFileEntry> {
        if (suFlavor == null) return DeviceOperate.ls(device, parentPath)
        return runInterruptible(Dispatchers.IO) {
            val command = DirectoryListing.command(remotePathArgument(parentPath))
            val listing = checkedSuShellOutput(device, command, suFlavor, SHELL_TIMEOUT_MS)
            DirectoryListing.parse(parentPath, listing)
        }
    }

    suspend fun pathType(
        device: IDevice,
        path: String,
        suFlavor: SuFlavor? = null
    ): DevicePathType {
        if (suFlavor == null) return DeviceOperate.pathType(device, path)
        return runInterruptible(Dispatchers.IO) {
            val target = remotePathArgument(path)
            val command = "if [ -d $target ]; then printf directory; " +
                "elif [ -e $target ] || [ -L $target ]; then printf file; else printf missing; fi"
            when (checkedSuShellOutput(device, command, suFlavor, SHELL_TIMEOUT_MS)) {
                "directory" -> DevicePathType.Directory
                "file" -> DevicePathType.File
                "missing" -> DevicePathType.Missing
                else -> throw IOException("ADB returned an invalid path type")
            }
        }
    }

    suspend fun fileMetadata(
        device: IDevice,
        path: String,
        suFlavor: SuFlavor? = null
    ): DeviceFileMetadata? {
        if (suFlavor == null) return DeviceOperate.fileMetadata(device, path)
        return runInterruptible(Dispatchers.IO) {
            val format = "%a|%s|%u|%g|%U|%G|%x|%y|%z|%i|%h"
            val command = "stat -c ${quoteShellArgument(format)} -- ${remotePathArgument(path)}"
            try {
                parseFileMetadata(checkedSuShellOutput(device, command, suFlavor, SHELL_TIMEOUT_MS))
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun mkdir(
        device: IDevice,
        path: String,
        auth: Int,
        suFlavor: SuFlavor? = null
    ) {
        if (suFlavor == null) {
            DeviceOperate.mkdir(device, path, auth)
            return
        }
        runInterruptible(Dispatchers.IO) {
            checkedSuShellOutput(device, "mkdir -m $auth -- ${remotePathArgument(path)}", suFlavor, SHELL_TIMEOUT_MS)
        }
    }

    suspend fun touch(
        device: IDevice,
        path: String,
        suFlavor: SuFlavor? = null
    ) {
        if (suFlavor == null) {
            DeviceOperate.touch(device, path)
            return
        }
        runInterruptible(Dispatchers.IO) {
            checkedSuShellOutput(device, "touch -- ${remotePathArgument(path)}", suFlavor, SHELL_TIMEOUT_MS)
        }
    }

    suspend fun rm(
        device: IDevice,
        paths: List<String>,
        suFlavor: SuFlavor? = null
    ) {
        if (suFlavor == null) {
            DeviceOperate.rm(device, paths)
            return
        }
        if (paths.isEmpty()) return
        val arguments = paths.joinToString(" ") {
            val segments = it.split('/').filter(String::isNotEmpty)
            require(segments.isNotEmpty() && segments.none { segment -> segment == "." || segment == ".." }) {
                "Cannot remove a path that points to the root or a relative directory"
            }
            remotePathArgument(it)
        }
        runInterruptible(Dispatchers.IO) {
            checkedSuShellOutput(device, "rm -rf -- $arguments", suFlavor, SHELL_TIMEOUT_MS)
        }
    }

    suspend fun mv(
        device: IDevice,
        start: String,
        end: String,
        suFlavor: SuFlavor? = null
    ) {
        if (suFlavor == null) {
            DeviceOperate.mv(device, start, end)
            return
        }
        runInterruptible(Dispatchers.IO) {
            val command = "mv -- ${remotePathArgument(start)} ${remotePathArgument(end)}"
            checkedSuShellOutput(device, command, suFlavor, SHELL_TIMEOUT_MS)
        }
    }

    suspend fun uploadWithSu(
        device: IDevice,
        executable: String,
        files: List<String>,
        remoteDirectory: String,
        suFlavor: SuFlavor,
        onProgress: (AdbTransferProgress) -> Unit
    ) {
        if (files.isEmpty()) return
        val stageDir = "$STAGE_PARENT/.easyadb-su-up-${UUID.randomUUID()}"
        val failures = mutableListOf<String>()
        try {
            DeviceOperate.mkdir(device, stageDir, 777)
            for ((index, localPath) in files.withIndex()) {
                val file = File(localPath)
                try {
                    AdbTransfer.upload(device, executable, listOf(localPath), stageDir) { progress ->
                        onProgress(progress.copy(item = index + 1, itemCount = files.size))
                    }
                    val stagedPath = "$stageDir/${file.name}"
                    val targetPath = "${remoteDirectory.trimEnd('/')}/${file.name}"
                    runInterruptible(Dispatchers.IO) {
                        val moveCommand = buildString {
                            if (file.isDirectory) {
                                append("rm -rf -- ${remotePathArgument(targetPath)} && ")
                            }
                            append("cp -rf -- ${remotePathArgument(stagedPath)} ${remotePathArgument(targetPath)} ")
                            append("&& rm -rf -- ${remotePathArgument(stagedPath)}")
                        }
                        checkedSuShellOutput(device, moveCommand, suFlavor, TRANSFER_OP_TIMEOUT_MS)
                    }
                } catch (exception: Exception) {
                    if (exception is InterruptedException || exception is CancellationException) throw exception
                    failures.add("${file.name}: ${exception.message ?: exception.javaClass.simpleName}")
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    runInterruptible(Dispatchers.IO) {
                        checkedSuShellOutput(device, "rm -rf -- ${remotePathArgument(stageDir)}", suFlavor, SHELL_TIMEOUT_MS)
                    }
                }
            }
        }
        if (failures.isNotEmpty()) throw IOException(failures.joinToString("\n"))
    }

    suspend fun downloadWithSu(
        device: IDevice,
        executable: String,
        files: List<DeviceFileEntry>,
        localDirectory: String,
        suFlavor: SuFlavor,
        onProgress: (AdbTransferProgress) -> Unit
    ) {
        if (files.isEmpty()) return
        val stageDir = "$STAGE_PARENT/.easyadb-su-down-${UUID.randomUUID()}"
        val failures = mutableListOf<String>()
        try {
            runInterruptible(Dispatchers.IO) {
                checkedSuShellOutput(
                    device,
                    "mkdir -m 755 -- ${remotePathArgument(stageDir)}",
                    suFlavor,
                    SHELL_TIMEOUT_MS
                )
            }
            for ((index, entry) in files.withIndex()) {
                val stagedPath = "$stageDir/${entry.name}"
                try {
                    runInterruptible(Dispatchers.IO) {
                        // Avoid `cp -a` so staged copies inherit shell_data_file SELinux label under /data/local/tmp.
                        val stageCommand = if (entry.type == FileListingService.TYPE_FILE) {
                            "cat -- ${remotePathArgument(entry.absolutePath)} > ${remotePathArgument(stagedPath)} " +
                                "&& chmod 644 -- ${remotePathArgument(stagedPath)}"
                        } else {
                            "cp -rf -- ${remotePathArgument(entry.absolutePath)} ${remotePathArgument(stagedPath)} " +
                                "&& chmod -R a+rX -- ${remotePathArgument(stagedPath)}"
                        }
                        checkedSuShellOutput(device, stageCommand, suFlavor, TRANSFER_OP_TIMEOUT_MS)
                    }
                    val stagedEntry = entry.copy(absolutePath = stagedPath)
                    AdbTransfer.download(device, executable, listOf(stagedEntry), localDirectory) { progress ->
                        onProgress(progress.copy(item = index + 1, itemCount = files.size))
                    }
                } catch (exception: Exception) {
                    if (exception is InterruptedException || exception is CancellationException) throw exception
                    failures.add("${entry.name}: ${exception.message ?: exception.javaClass.simpleName}")
                } finally {
                    withContext(NonCancellable) {
                        runCatching {
                            runInterruptible(Dispatchers.IO) {
                                checkedSuShellOutput(
                                    device,
                                    "rm -rf -- ${remotePathArgument(stagedPath)}",
                                    suFlavor,
                                    SHELL_TIMEOUT_MS
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    runInterruptible(Dispatchers.IO) {
                        checkedSuShellOutput(device, "rm -rf -- ${remotePathArgument(stageDir)}", suFlavor, SHELL_TIMEOUT_MS)
                    }
                }
            }
        }
        if (failures.isNotEmpty()) throw IOException(failures.joinToString("\n"))
    }

    private fun remotePathArgument(path: String): String {
        require(path.startsWith('/') && '\u0000' !in path) { "An absolute Android path is required" }
        return quoteShellArgument(path)
    }

    private fun checkedSuShellOutput(
        device: IDevice,
        command: String,
        flavor: SuFlavor,
        timeoutMillis: Long
    ): String {
        val marker = "easyadb-exit-${UUID.randomUUID()}:"
        val innerCommand = "$command; printf '\\n%s%d\\n' '$marker' \"\$?\""
        val output = collectShellOutput(device, wrapSuCommand(innerCommand, flavor), timeoutMillis)
            .trimEnd('\r', '\n')
        val status = output.lineSequence().lastOrNull()?.takeIf { it.startsWith(marker) }
            ?.removePrefix(marker)?.toIntOrNull()
        val commandOutput = output.substringBeforeLast("\n$marker").removeSuffix("\r")
        if (status != 0) {
            throw IOException(commandOutput.trimEnd().ifBlank { "ADB su command did not report successful completion" })
        }
        return commandOutput
    }

    private fun collectShellOutput(device: IDevice, command: String, timeoutMillis: Long): String =
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(collectShellBytes(device, command, timeoutMillis))).toString()

    private fun collectShellBytes(device: IDevice, command: String, timeoutMillis: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val receiver = object : IShellOutputReceiver {
            override fun isCancelled() = Thread.currentThread().isInterrupted
            override fun addOutput(data: ByteArray, offset: Int, length: Int) {
                output.write(data, offset, length)
            }
            override fun flush() = Unit
        }
        device.executeShellCommand(command, receiver, timeoutMillis, timeoutMillis, TimeUnit.MILLISECONDS)
        return output.toByteArray()
    }
}
