package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import com.android.ddmlib.IShellOutputReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.jetbrains.skiko.hostOs
import java.awt.Image
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.TimeUnit

object DeviceOperate {
    private const val TAG = "DeviceOperate"

    private val device
        get() = DeviceManager.device.value

    private const val CMD_CLOSE_TIMEOUT = 3
    private const val SHELL_TIMEOUT_MS = 10_000L
    private val windowsDeviceNames = Regex("(?i)(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]|CONIN\\$|CONOUT\\$)")

    /**
     * top命令查询的字段
     */
    private val topColumns =
        listOf("pid", "user", "%cpu", "time+", "%mem", "virt", "res", "shr", "name")
    val topHeadColumns = listOf("pid", "user", "cpu", "time", "mem", "virt", "res", "shr")

    suspend fun startApp(packageName: String) {
        val activity = getLaunchActivity(packageName)
        if (activity.isBlank()) shell("monkey -p $packageName -v 1") else shell(
            "am start $activity"
        )
    }

    fun forceStop(applicationName: String) {
        Log.i(TAG, "adb shell force-stop $applicationName")
        device?.forceStop(applicationName)
    }

    fun clear(applicationName: String) {
        shell("pm clear $applicationName")
    }

    /**
     * 需要设备root后，未root的机器推荐forceStop
     */
    fun kill(pids: List<String>) {
        val pidStr = pids.joinToString(" ")
        Log.i(TAG, "adb shell kill $pidStr")
        shell("kill $pidStr")
    }

    suspend fun rm(device: IDevice, paths: List<String>) {
        if (paths.isEmpty()) return
        val arguments = paths.joinToString(" ") {
            val segments = it.split('/').filter(String::isNotEmpty)
            require(segments.isNotEmpty() && segments.none { segment -> segment == "." || segment == ".." }) {
                "Cannot remove a path that points to the root or a relative directory"
            }
            remotePathArgument(it)
        }
        checkedShell(device, "rm -rf -- $arguments")
    }

    /**
     * mv 命令
     * @param start 开始路径
     * @param end 目标路径
     */
    suspend fun mv(device: IDevice, start: String, end: String) {
        checkedShell(device, "mv -- ${remotePathArgument(start)} ${remotePathArgument(end)}")
    }

    fun inputKey(key: Int) {
        Log.i(TAG, "adb shell input keyevent $key")
        shell("input keyevent $key")
    }

    fun reboot() {
        Log.i(TAG, "adb reboot")
        device?.reboot(null)
    }

    suspend fun path(packageName: String): String {
        return queryShell("pm path $packageName")
    }

    suspend fun mkdir(device: IDevice, path: String, auth: Int) {
        checkedShell(device, "mkdir -m $auth -- ${remotePathArgument(path)}")
    }

    suspend fun touch(device: IDevice, path: String) {
        checkedShell(device, "touch -- ${remotePathArgument(path)}")
    }


    /**
     * 查找应用启动activity
     * @param packageName 包名
     */
    private suspend fun getLaunchActivity(packageName: String): String {
        val launchActivity = queryShell("dumpsys package $packageName -A 1 MAIN")
        if (launchActivity.isBlank()) return ""
        val outLines = launchActivity.lines()
        if (outLines.isEmpty()) {
            return ""
        } else {
            for (value in outLines) {
                if (value.contains("$packageName/")) {
                    return value.substring(
                        value.indexOf("$packageName/")
                    ).substringBefore(' ')
                }
            }
            return ""
        }
    }

    fun push(
        device: IDevice,
        files: List<String>,
        remotePath: String,
        autoCloseEnabled: Boolean = true,
        autoCloseTimeoutSeconds: Int = CMD_CLOSE_TIMEOUT,
        scriptDirectory: File
    ) {
        val adb = adbCommand(device, "push")
        val commands = files.map { path ->
            adb + listOf(path, "${remotePath.trimEnd('/')}/${File(path).name}")
        }
        AdbTerminal.launch(commands, scriptDirectory, autoCloseEnabled, autoCloseTimeoutSeconds)
    }

    fun pull(
        device: IDevice,
        files: List<String>,
        localPath: String,
        autoCloseEnabled: Boolean = true,
        autoCloseTimeoutSeconds: Int = CMD_CLOSE_TIMEOUT,
        scriptDirectory: File
    ) {
        val adb = adbCommand(device, "pull")
        val commands = files.map { path ->
            adb + listOf(path, downloadFile(localPath, path.substringAfterLast('/')).path)
        }
        AdbTerminal.launch(commands, scriptDirectory, autoCloseEnabled, autoCloseTimeoutSeconds)
    }

    fun install(
        device: IDevice,
        localApkPath: String,
        autoCloseTimeoutSeconds: Int = CMD_CLOSE_TIMEOUT,
        autoCloseEnabled: Boolean = true,
        scriptDirectory: File
    ) {
        val command = adbCommand(device, "install") + localApkPath
        AdbTerminal.launch(listOf(command), scriptDirectory, autoCloseEnabled, autoCloseTimeoutSeconds)
    }

    private fun adbCommand(device: IDevice, operation: String) =
        listOf(DeviceManager.adbExecutablePath.value, "-s", device.serialNumber, operation)

    private fun downloadFile(directory: String, name: String): File {
        require(name.isNotEmpty() && name != "." && name != "..") { "Invalid download filename" }
        if (hostOs.isWindows) {
            require(
                name.last() !in " ." && name.none { it < ' ' || it in "<>:\"/\\|?*" } &&
                    !windowsDeviceNames.matches(name.substringBefore('.').trimEnd())
            ) { "Windows does not support this filename: $name" }
        }
        return File(directory, name)
    }

    /**
     * 卸载应用
     * @param packageName 应用包名
     * @return null success else error msg
     */
    fun uninstall(packageName: String): String? {
        return device?.uninstallPackage(packageName)
    }

    /**
     * 截图
     */
    fun screenshot(): Image? {
        return device?.screenshot?.asBufferedImage()
    }

    suspend fun findCurrentActivity(): String {
        val shell = queryShell("dumpsys window | grep mCurrentFocus")
        val regex = Regex(pattern = """\s\S+/\S+}""")
        return regex.find(shell)?.value?.replace("}", "")?.trim() ?: ""
    }

    suspend fun ls(device: IDevice, parentPath: String): List<DeviceFileEntry> =
        runInterruptible(Dispatchers.IO) {
            val command = DirectoryListing.command(remotePathArgument(parentPath))
            val listing = checkedShellOutput(device, command, SHELL_TIMEOUT_MS)
            DirectoryListing.parse(parentPath, listing)
        }

    /**
     * 控制状态栏
     * @param show 显示、隐藏
     */
    fun controlStatusbar(show: Boolean) {
        shell("service call statusbar ${if (show) 1 else 2}")
    }

    fun openSettings() {
        shell("am start  -n com.android.settings/com.android.settings.Settings")
    }

    fun tcpip(port: Int = 5555) {
        CmdUtil.run("${DeviceManager.adbExecutablePath.value} -s ${device?.serialNumber} tcpip $port")
    }

    /**
     * 清理logcat缓存
     */
    fun logcatC() = shell("logcat -c")

    /**
     * 获取安装应用列表
     * @param filter 过滤关键词
     * @param thirdApp 是否第三方应用
     */
    suspend fun getAppList(filter: String, thirdApp: Boolean = false): List<AppInfo> {
        val thirdPostfix = if (thirdApp) " -3" else ""
        val postfix = if (filter.isEmpty()) "" else " | grep -E '$filter'"
        val command = "pm list packages -f $thirdPostfix$postfix"
        Log.d(TAG, command)
        val result = queryShell(command)
        return result.split("\n")
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val lastEqualIndex = line.lastIndexOf("=")
                if (lastEqualIndex != -1) {
                    val path = line.take(lastEqualIndex).removePrefix("package:")
                    val packageName = line.substring(lastEqualIndex + 1)
                    AppInfo(
                        path = path,
                        packageName = packageName,
                    )
                } else {
                    null
                }
            }
    }

    suspend fun getAppVersion(packageName: String): Map<String, String> {
        val command = "dumpsys package $packageName | grep version"
        val result = queryShell(command)

        val versionMap = mutableMapOf<String, String>()

        result.split("\n").forEach { line ->
            val trimmedLine = line.trim()
            if (trimmedLine.contains("versionCode=")) {
                val versionCode = trimmedLine.substringAfter("versionCode=").substringBefore(" ")
                versionMap["versionCode"] = versionCode
            }

            if (trimmedLine.contains("minSdk=")) {
                val minSdk = trimmedLine.substringAfter("minSdk=").substringBefore(" ")
                versionMap["minSdk"] = minSdk
            }

            if (trimmedLine.contains("targetSdk=")) {
                val targetSdk = trimmedLine.substringAfter("targetSdk=").substringBefore(" ")
                versionMap["targetSdk"] = targetSdk
            }

            if (trimmedLine.contains("versionName=")) {
                val versionName = trimmedLine.substringAfter("versionName=").trim()
                versionMap["versionName"] = versionName
            }
        }

        return versionMap
    }

    /**
     * 获取文件大小并格式化为合适的单位
     * @param packageName 文件包名
     * @return 格式化后的文件大小字符串（GB、MB或KB）
     */
    suspend fun getFileSize(packageName: String): String {
        return try {
            val command = "pm path $packageName | cut -d: -f2 | xargs stat -c %s"
            val result = queryShell(command)
            val sizeInBytes = result.trim().toLongOrNull() ?: 0L

            when {
                sizeInBytes >= 1024 * 1024 * 1024 -> {
                    val sizeInGB = sizeInBytes / (1024.0 * 1024.0 * 1024.0)
                    String.format("%.2f GB", sizeInGB)
                }

                sizeInBytes >= 1024 * 1024 -> {
                    val sizeInMB = sizeInBytes / (1024.0 * 1024.0)
                    String.format("%.2f MB", sizeInMB)
                }

                sizeInBytes >= 1024 -> {
                    val sizeInKB = sizeInBytes / 1024.0
                    String.format("%.2f KB", sizeInKB)
                }

                else -> {
                    "$sizeInBytes B"
                }
            }
        } catch (_: Exception) {
            "Unknown"
        }
    }

    /**
     * 获取当前进程信息
     */
    suspend fun getProcessList(filter: String): List<ProcessInfo> {
        // 第一次尝试：使用 `top -b -n 1 -o <column>` 格式
        val postfix = if (filter.isEmpty()) "" else " | grep -E '$filter'"
        val command = topColumns.joinToString(" -o ", "top -b -n 1 -o ", postfix)
        Log.d(TAG, "command = $command")
        val result = queryShell(command)
        var processes = parseTopOutput(result, topColumns)

        // 如果第一次解析失败（可能是旧版 top），尝试通用 `top -n 1` 格式
        if (processes.isEmpty()) {
            val cmd = "top -n 1$postfix"
            val fallbackResult = queryShell(cmd)
            val fallbackColumns = fallbackResult.split("\n")
                .firstOrNull { it.trim().startsWith("PID") }
                ?.trim()
                ?.split("\\s+".toRegex())
                ?.map { column ->
                    when (column.lowercase()) {
                        "cpu%" -> "%cpu"
                        "uid" -> "user"
                        "rss" -> "res"
                        else -> column.lowercase()
                    }
                } ?: topColumns // 如果仍然无法解析，使用默认列名
            processes = parseTopOutput(fallbackResult, fallbackColumns)
        }
        return processes
    }

    private fun parseTopOutput(output: String, columns: List<String>): List<ProcessInfo> {
        val lines = output.split("\n")
        var startIndex = 0

        // 查找表头行（以 "PID" 开头）
        for (i in lines.indices) {
            if (lines[i].trim().startsWith("PID") || lines[i].trim().endsWith("%host")) {
                startIndex = i + 1
                break
            }
        }

        if (startIndex < lines.size && lines[startIndex].trim().startsWith("PID")) {
            startIndex += 1
        }

        return lines.drop(startIndex)
            .filter { it.trim().isNotEmpty() }
            .map { line ->
                val parts = line.trim().split("\\s+".toRegex())
                val process = mutableMapOf<String, String>()

                columns.forEachIndexed { index, column ->
                    process[column] = if (column == "args") {
                        parts.drop(index).joinToString(" ")
                    } else {
                        parts.getOrNull(index) ?: ""
                    }
                }

                ProcessInfo(
                    pid = process["pid"] ?: "",
                    user = process["user"] ?: "",
                    cpu = process["%cpu"] ?: "",
                    time = process["time+"] ?: "",
                    mem = process["%mem"] ?: "",
                    virt = process["virt"] ?: "",
                    res = process["res"] ?: "",
                    shr = process["shr"] ?: "",
                    name = process["name"] ?: "",
                    args = process["args"] ?: "",
                )
            }
            .filter { it.args != "top -b -n 1" } // 过滤掉 top 命令自身的进程
    }

    fun shell(command: String) = device?.executeShellCommand(command, EmptyReceiver())

    suspend fun queryShell(command: String): String {
        val target = device ?: return ""
        return try {
            readShellOutput(target, command)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "ADB shell query failed: $command", exception)
            ""
        }
    }

    private fun remotePathArgument(path: String): String {
        require(path.startsWith('/') && '\u0000' !in path) { "An absolute Android path is required" }
        return quoteShellArgument(path)
    }

    private suspend fun checkedShell(device: IDevice, command: String) {
        runInterruptible(Dispatchers.IO) {
            checkedShellOutput(device, command, SHELL_TIMEOUT_MS)
        }
    }

    private fun checkedShellOutput(device: IDevice, command: String, timeoutMillis: Long): String {
        val marker = "easyadb-exit-${UUID.randomUUID()}:"
        val output = collectShellOutput(device, "$command; printf '\\n%s%d\\n' '$marker' \"\$?\"", timeoutMillis)
            .trimEnd('\r', '\n')
        val status = output.lineSequence().lastOrNull()?.takeIf { it.startsWith(marker) }
            ?.removePrefix(marker)?.toIntOrNull()
        val commandOutput = output.substringBeforeLast("\n$marker").removeSuffix("\r")
        if (status != 0) {
            throw IOException(commandOutput.trimEnd().ifBlank { "ADB did not report successful completion" })
        }
        return commandOutput
    }

    internal suspend fun readShellOutput(
        device: IDevice,
        command: String,
        timeoutMillis: Long = SHELL_TIMEOUT_MS
    ): String = runInterruptible(Dispatchers.IO) {
        collectShellOutput(device, command, timeoutMillis).replace("\r\n", "\n").trimEnd('\r', '\n')
    }

    private fun collectShellOutput(device: IDevice, command: String, timeoutMillis: Long): String {
        val output = ByteArrayOutputStream()
        val receiver = object : IShellOutputReceiver {
            override fun isCancelled() = Thread.currentThread().isInterrupted
            override fun addOutput(data: ByteArray, offset: Int, length: Int) {
                output.write(data, offset, length)
            }
            override fun flush() = Unit
        }
        device.executeShellCommand(command, receiver, timeoutMillis, timeoutMillis, TimeUnit.MILLISECONDS)
        return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(output.toByteArray())).toString()
    }
}
