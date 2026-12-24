package me.newbieeming.ddmlib

import com.android.ddmlib.FileListingService
import com.android.ddmlib.IDevice
import com.android.ddmlib.IShellOutputReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * 远端文件类型与版本信息快照
 */
enum class RemoteFileKind {
    RegularFile,
    Directory,
    Special,
    Missing
}

data class DeviceFileVersion(
    val size: Long,
    val modifiedEpochSeconds: Long,
    val inode: Long
) {
    fun toStatToken(): String = "$size|$modifiedEpochSeconds|$inode"
}

data class RemoteFileStat(
    val kind: RemoteFileKind,
    val size: Long?,
    val version: DeviceFileVersion?
)

class FileConflictException(message: String) : IOException(message)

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
    private const val STAGE_PRIVATE_MODE = 700
    private const val EXIT_CODE_CONFLICT = 75
    private const val CONFLICT_MARKER = "EASYADB_CONFLICT"
    private const val STAT_FORMAT_FULL = "%F|%s|%Y|%i"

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
            val output = DeviceOperate.collectShellOutput(device, script, PROBE_TIMEOUT_MS)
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

    /**
     * 读取远端路径的真实类型、大小与版本快照（跟随符号链接）
     *
     * @param device 目标设备
     * @param path 设备端绝对路径
     * @param suFlavor 当前 su 调用方式，为空时使用普通 shell
     * @return 文件状态信息，路径不存在或无法查询时返回对应状态或 null
     */
    suspend fun readRemoteFileStat(
        device: IDevice,
        path: String,
        suFlavor: SuFlavor? = null
    ): RemoteFileStat? = runInterruptible(Dispatchers.IO) {
        val target = remotePathArgument(path)
        val command = "if [ ! -e $target ] && [ ! -L $target ]; then printf 'MISSING'; " +
            "else stat -L -c ${quoteShellArgument(STAT_FORMAT_FULL)} -- $target; fi"
        try {
            val output = if (suFlavor != null) {
                checkedSuShellOutput(device, command, suFlavor, SHELL_TIMEOUT_MS)
            } else {
                DeviceOperate.checkedShellOutput(device, command, SHELL_TIMEOUT_MS)
            }
            parseRemoteFileStat(output.trim())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: InterruptedException) {
            throw exception
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 在设备端先校验普通文件并按上限截断到临时文件后下载，避免未知大小或增长文件撑爆内存
     *
     * @param device 目标设备
     * @param executable ADB 可执行文件路径
     * @param entry 目标文件条目
     * @param localName 本地文件名
     * @param localDirectory 本地临时目录
     * @param maxBytes 允许读取的最大字节数
     * @param suFlavor 当前 su 调用方式，为空时使用普通 shell
     */
    suspend fun downloadFilePrefix(
        device: IDevice,
        executable: String,
        entry: DeviceFileEntry,
        localName: String,
        localDirectory: String,
        maxBytes: Long,
        suFlavor: SuFlavor? = null
    ) {
        val stageDir = "$STAGE_PARENT/.easyadb-preview-${UUID.randomUUID()}"
        val stagedPath = "$stageDir/$localName"
        try {
            val stageMode = if (suFlavor != null) "755" else "700"
            val copyMode = if (suFlavor != null) " && chmod 644 -- ${remotePathArgument(stagedPath)}" else ""
            val command = "mkdir -m $stageMode -- ${remotePathArgument(stageDir)} " +
                "&& head -c $maxBytes -- ${remotePathArgument(entry.absolutePath)} > ${remotePathArgument(stagedPath)}" +
                copyMode
            runInterruptible(Dispatchers.IO) {
                if (suFlavor != null) {
                    checkedSuShellOutput(device, command, suFlavor, TRANSFER_OP_TIMEOUT_MS)
                } else {
                    DeviceOperate.checkedShellOutput(device, command, TRANSFER_OP_TIMEOUT_MS)
                }
            }
            currentCoroutineContext().ensureActive()
            val stagedEntry = entry.copy(name = localName, absolutePath = stagedPath)
            AdbTransfer.download(device, executable, listOf(stagedEntry), localDirectory) {}
        } finally {
            withContext(NonCancellable) {
                cleanupStageDirectory(device, stageDir, suFlavor)
            }
        }
    }

    /**
     * 上传到私有临时目录后，在目标目录内准备并校验新文件，最后原子替换目标文件
     *
     * @param device 目标设备
     * @param executable ADB 可执行文件路径
     * @param localFile 待上传的本地文件
     * @param remotePath 需要覆盖的设备文件绝对路径
     * @param suFlavor 当前 su 调用方式，为空时使用普通 shell
     * @param expectedVersion 保存前期望的远端文件版本，不匹配时抛出 [FileConflictException]
     */
    suspend fun writeFileInPlace(
        device: IDevice,
        executable: String,
        localFile: File,
        remotePath: String,
        suFlavor: SuFlavor? = null,
        expectedVersion: DeviceFileVersion? = null
    ) {
        require(remotePath.startsWith('/') && remotePath.length > 1 && !remotePath.endsWith('/') && '\u0000' !in remotePath) {
            "A regular absolute Android file path is required"
        }
        val stageDir = "$STAGE_PARENT/.easyadb-write-${UUID.randomUUID()}"
        val stagedPath = "$stageDir/${localFile.name}"
        val tempPath = buildSiblingTempPath(remotePath)
        try {
            DeviceOperate.mkdir(device, stageDir, STAGE_PRIVATE_MODE)
            AdbTransfer.upload(device, executable, listOf(localFile.absolutePath), stageDir) {}
            currentCoroutineContext().ensureActive()
            val command = buildAtomicWriteScript(
                stagedPath = stagedPath,
                remotePath = remotePath,
                tempPath = tempPath,
                expectedVersion = expectedVersion
            )
            try {
                runInterruptible(Dispatchers.IO) {
                    if (suFlavor != null) {
                        checkedSuShellOutput(device, command, suFlavor, TRANSFER_OP_TIMEOUT_MS)
                    } else {
                        DeviceOperate.checkedShellOutput(device, command, TRANSFER_OP_TIMEOUT_MS)
                    }
                }
            } catch (exception: IOException) {
                if (exception.message?.contains(CONFLICT_MARKER) == true) {
                    throw FileConflictException("Remote file changed before save")
                }
                throw exception
            }
        } finally {
            withContext(NonCancellable) {
                cleanupStageDirectory(device, stageDir, suFlavor)
            }
        }
    }

    internal fun parseRemoteFileStat(raw: String): RemoteFileStat? {
        if (raw == "MISSING") return RemoteFileStat(RemoteFileKind.Missing, null, null)
        val parts = raw.split('|')
        if (parts.size < 4) return null
        val typeLabel = parts[0].trim().lowercase()
        val kind = when {
            typeLabel.contains("regular") -> RemoteFileKind.RegularFile
            typeLabel.contains("directory") -> RemoteFileKind.Directory
            else -> RemoteFileKind.Special
        }
        val size = parts[1].trim().toLongOrNull()
        val modified = parts[2].trim().toLongOrNull()
        val inode = parts[3].trim().toLongOrNull()
        val version = if (size != null && modified != null && inode != null) {
            DeviceFileVersion(size, modified, inode)
        } else null
        return RemoteFileStat(kind, size, version)
    }

    internal fun buildSiblingTempPath(remotePath: String): String {
        val parent = remotePath.substringBeforeLast('/').ifEmpty { "/" }
        val prefix = if (parent == "/") "" else parent
        return "$prefix/.easyadb-tmp-${UUID.randomUUID()}"
    }

    internal fun buildAtomicWriteScript(
        stagedPath: String,
        remotePath: String,
        tempPath: String,
        expectedVersion: DeviceFileVersion?
    ): String {
        val staged = remotePathArgument(stagedPath)
        val target = remotePathArgument(remotePath)
        val tmp = remotePathArgument(tempPath)
        val versionCheck = if (expectedVersion != null) {
            val expected = quoteShellArgument(expectedVersion.toStatToken())
            "actual=${'$'}(stat -c '%s|%Y|%i' -- $target 2>/dev/null || true); " +
                "if [ \"${'$'}actual\" != $expected ]; then echo '$CONFLICT_MARKER'; exit $EXIT_CODE_CONFLICT; fi; "
        } else ""
        return buildString {
            append("[ -f $staged ] && [ ! -L $staged ] || { echo 'Staged file is missing or not regular'; exit 1; }; ")
            append("[ -f $target ] && [ ! -L $target ] || { echo 'Target path is not a regular file'; exit 1; }; ")
            append(versionCheck)
            append("rm -f -- $tmp; ")
            append("trap 'rm -f -- $tmp' EXIT; ")
            append("mode=${'$'}(stat -c '%a' -- $target) || exit 1; ")
            append("ug=${'$'}(stat -c '%u:%g' -- $target) || exit 1; ")
            append("ctx=${'$'}(stat -c '%C' -- $target 2>/dev/null || true); ")
            append("cp -- $staged $tmp || exit 1; ")
            append("src_sz=${'$'}(wc -c < $staged | tr -d ' \\t\\r\\n') || exit 1; ")
            append("dst_sz=${'$'}(wc -c < $tmp | tr -d ' \\t\\r\\n') || exit 1; ")
            append("[ \"${'$'}src_sz\" = \"${'$'}dst_sz\" ] || { echo 'Staged copy size mismatch'; exit 1; }; ")
            append("chmod \"${'$'}mode\" -- $tmp || exit 1; ")
            append("if [ \"${'$'}(id -u)\" = '0' ]; then chown \"${'$'}ug\" -- $tmp || exit 1; fi; ")
            append("if [ -n \"${'$'}ctx\" ] && [ \"${'$'}ctx\" != '?' ]; then ")
            append("tmp_ctx=${'$'}(stat -c '%C' -- $tmp 2>/dev/null || true); ")
            append("if [ \"${'$'}tmp_ctx\" != \"${'$'}ctx\" ]; then ")
            append("chcon \"${'$'}ctx\" -- $tmp || { echo 'Failed to preserve SELinux context'; exit 1; }; fi; fi; ")
            append("mv -f -- $tmp $target || exit 1; ")
            append("trap - EXIT")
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
            DeviceOperate.mkdir(device, stageDir, STAGE_PRIVATE_MODE)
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

    private suspend fun cleanupStageDirectory(device: IDevice, stageDir: String, suFlavor: SuFlavor?) {
        try {
            if (suFlavor != null) {
                runInterruptible(Dispatchers.IO) {
                    checkedSuShellOutput(
                        device,
                        "rm -rf -- ${remotePathArgument(stageDir)}",
                        suFlavor,
                        SHELL_TIMEOUT_MS
                    )
                }
            } else {
                DeviceOperate.rm(device, listOf(stageDir))
            }
        } catch (exception: InterruptedException) {
            throw exception
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
        }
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
    ): String = DeviceOperate.checkedShellOutput(
        device = device,
        command = command,
        timeoutMillis = timeoutMillis,
        errorMessage = "ADB su command did not report successful completion",
        commandWrapper = { wrapSuCommand(it, flavor) }
    )
}
