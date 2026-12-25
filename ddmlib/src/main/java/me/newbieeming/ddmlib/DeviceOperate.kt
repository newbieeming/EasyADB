package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import com.android.ddmlib.IShellOutputReceiver
import com.android.ddmlib.RawImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.awt.Image
import java.awt.color.ICC_ColorSpace
import java.awt.color.ICC_Profile
import java.awt.image.BufferedImage
import java.awt.image.DataBuffer
import java.awt.image.DataBufferInt
import java.awt.image.DirectColorModel
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.TimeUnit

object DeviceOperate {
    private const val TAG = "DeviceOperate"

    private val device
        get() = DeviceManager.device.value

    private const val SHELL_TIMEOUT_MS = 10_000L
    private val WHITESPACE_REGEX = Regex("\\s+")

    /**
     * top命令查询的字段
     */
    private val topColumns =
        listOf("pid", "user", "%cpu", "time+", "%mem", "virt", "res", "shr", "name")
    val topHeadColumns = listOf("pid", "user", "cpu", "time", "mem", "virt", "res", "shr")

    suspend fun startApp(packageName: String, target: IDevice? = device) {
        val activity = getLaunchActivity(packageName, target)
        val command = if (activity.isBlank()) "monkey -p ${quoteShellArgument(packageName)} -v 1"
            else "am start ${quoteShellArgument(activity)}"
        target?.let { checkedShell(it, command) }
    }

    fun forceStop(applicationName: String, target: IDevice? = device) {
        Log.i(TAG, "adb shell force-stop $applicationName")
        target?.forceStop(applicationName)
    }

    suspend fun clear(applicationName: String, target: IDevice? = device) {
        target?.let { checkedShell(it, "pm clear ${quoteShellArgument(applicationName)}") }
    }

    /**
     * 需要设备root后，未root的机器推荐forceStop
     */
    suspend fun kill(pids: List<String>, target: IDevice? = device) {
        val pidStr = pids.joinToString(" ") { requireNotNull(it.toIntOrNull()?.takeIf { pid -> pid > 0 }).toString() }
        Log.i(TAG, "adb shell kill $pidStr")
        target?.let { checkedShell(it, "kill $pidStr") }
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

    fun inputKey(key: Int, target: IDevice? = device) {
        Log.i(TAG, "adb shell input keyevent $key")
        shell("input keyevent $key", target)
    }

    fun reboot(target: IDevice? = device) {
        Log.i(TAG, "adb reboot")
        target?.reboot(null)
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
    private suspend fun getLaunchActivity(packageName: String, target: IDevice?): String {
        val launchActivity = queryShell("dumpsys package ${quoteShellArgument(packageName)} -A 1 MAIN", target)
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

    /**
     * 卸载应用
     * @param packageName 应用包名
     * @return null success else error msg
     */
    fun uninstall(packageName: String, target: IDevice? = device): String? {
        return target?.uninstallPackage(packageName)
    }

    /**
     * 截图
     */
    fun screenshot(target: IDevice? = device): Image? {
        val rawImage = target?.screenshot ?: return null
        return toBufferedImage(rawImage)
    }

    /**
     * 兼容转换 RawImage 为 BufferedImage，避免 ddmlib 在缺失 colorProfiles icc 资源时于 JDK 17+ 抛出 NPE
     */
    internal fun toBufferedImage(rawImage: RawImage): BufferedImage {
        val image = createBufferedImage(rawImage)
        val width = rawImage.width
        val height = rawImage.height
        val bytesPerPixel = rawImage.bpp / 8
        if (image.type == BufferedImage.TYPE_INT_ARGB) {
            val pixels = (image.raster.dataBuffer as DataBufferInt).data
            var dst = 0
            var src = 0
            val total = width * height
            while (dst < total) {
                pixels[dst++] = rawImage.getARGB(src)
                src += bytesPerPixel
            }
            return image
        }
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val argb = rawImage.getARGB((x + rowOffset) * bytesPerPixel)
                image.setRGB(x, y, argb)
            }
        }
        return image
    }

    private fun createBufferedImage(rawImage: RawImage): BufferedImage {
        val profileName = rawImage.profileName
        if (profileName != null) {
            val profile = loadIccProfile(profileName)
            if (profile != null) {
                val colorModel = DirectColorModel(
                    ICC_ColorSpace(profile),
                    32,
                    0x00ff0000,
                    0x0000ff00,
                    0x000000ff,
                    0xff000000.toInt(),
                    false,
                    DataBuffer.TYPE_INT
                )
                val raster = colorModel.createCompatibleWritableRaster(rawImage.width, rawImage.height)
                return BufferedImage(colorModel, raster, colorModel.isAlphaPremultiplied, null)
            }
        }
        return BufferedImage(rawImage.width, rawImage.height, BufferedImage.TYPE_INT_ARGB)
    }

    private fun loadIccProfile(profileName: String): ICC_Profile? {
        val stream = RawImage::class.java.classLoader?.getResourceAsStream("colorProfiles/$profileName")
            ?: return null
        return stream.use { input ->
            runCatching { ICC_Profile.getInstance(input) }.getOrNull()
        }
    }

    suspend fun findCurrentActivity(target: IDevice? = device): String {
        val shell = queryShell("dumpsys window | grep mCurrentFocus", target)
        val regex = Regex(pattern = """\s\S+/\S+}""")
        return regex.find(shell)?.value?.replace("}", "")?.trim() ?: ""
    }

    suspend fun findFocusedAppActivity(target: IDevice? = device): String {
        val current = target ?: return ""
        return UiHierarchyActivitySource.findFocusedAppActivity(current)
    }

    suspend fun dumpActivityViewHierarchy(component: String?, target: IDevice? = device): String {
        val current = target ?: throw IOException("No device selected")
        return UiHierarchyActivitySource.dumpActivityViewHierarchy(current, component)
    }

    suspend fun sendBroadcast(command: String, target: IDevice? = device): String {
        val current = target ?: throw IOException("No device selected")
        return readShellOutput(current, command)
    }

    suspend fun dumpBroadcastHistory(target: IDevice? = device): String {
        val current = target ?: throw IOException("No device selected")
        return readShellOutput(current, "dumpsys activity broadcasts", 12_000L)
    }

    suspend fun dumpUiHierarchyXml(target: IDevice? = device): String {
        val current = target ?: throw IOException("No device selected")
        return UiHierarchyCapture.capture(current)
    }

    suspend fun ls(device: IDevice, parentPath: String): List<DeviceFileEntry> =
        runInterruptible(Dispatchers.IO) {
            val command = DirectoryListing.command(remotePathArgument(parentPath))
            val listing = checkedShellOutput(device, command, SHELL_TIMEOUT_MS)
            DirectoryListing.parse(parentPath, listing)
        }

    suspend fun pathType(device: IDevice, path: String): DevicePathType = runInterruptible(Dispatchers.IO) {
        val command = pathTypeCommand(remotePathArgument(path))
        parsePathType(checkedShellOutput(device, command, SHELL_TIMEOUT_MS))
    }

    internal fun pathTypeCommand(target: String): String =
        "if [ -d $target ]; then printf directory; " +
            "elif [ -e $target ] || [ -L $target ]; then printf file; " +
            "else err=\$(ls -d -- $target 2>&1); " +
            "case \"\$err\" in *[Pp]ermission\\ denied*|*[Oo]peration\\ not\\ permitted*) printf denied ;; " +
            "*) printf missing ;; esac; fi"

    internal fun parsePathType(output: String): DevicePathType = when (output.trim()) {
        "directory" -> DevicePathType.Directory
        "file" -> DevicePathType.File
        "denied" -> DevicePathType.PermissionDenied
        "missing" -> DevicePathType.Missing
        else -> throw IOException("ADB returned an invalid path type")
    }

    suspend fun fileMetadata(device: IDevice, path: String): DeviceFileMetadata? =
        runInterruptible(Dispatchers.IO) {
            val format = "%a|%s|%u|%g|%U|%G|%x|%y|%z|%i|%h"
            val command = "stat -c ${quoteShellArgument(format)} -- ${remotePathArgument(path)}"
            try {
                parseFileMetadata(checkedShellOutput(device, command, SHELL_TIMEOUT_MS))
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                null
            }
        }

    /**
     * 控制状态栏
     * @param show 显示、隐藏
     */
    fun controlStatusbar(show: Boolean, target: IDevice? = device) {
        shell("service call statusbar ${if (show) 1 else 2}", target)
    }

    fun openSettings(target: IDevice? = device) {
        shell("am start -n com.android.settings/com.android.settings.Settings", target)
    }

    suspend fun tcpip(port: Int = 5555, target: IDevice? = device): String {
        require(port in 1..65535) { "Port must be between 1 and 65535" }
        val current = target ?: throw IOException("No device selected")
        val executable = checkNotNull(DeviceManager.adbExecutablePath.value) { "ADB is not configured" }
        return AdbTransfer.tcpip(current, executable, port)
    }

    suspend fun usb(target: IDevice? = device): String {
        val current = target ?: throw IOException("No device selected")
        val executable = checkNotNull(DeviceManager.adbExecutablePath.value) { "ADB is not configured" }
        return AdbTransfer.usb(current, executable)
    }

    suspend fun queryTcpIpPort(target: IDevice? = device): TcpIpPortStatus {
        val current = target ?: return TcpIpPortStatus.Unknown
        val output = queryShell(
            "printf 'service=%s\\npersist=%s\\n' \"\$(getprop service.adb.tcp.port)\" \"\$(getprop persist.adb.tcp.port)\"",
            current
        )
        return parseTcpIpPortStatus(output)
    }

    /**
     * 清理logcat缓存
     */
    fun logcatC(target: IDevice? = device) = shell("logcat -c", target)

    /**
     * 获取安装应用列表
     * @param filter 过滤关键词
     * @param thirdApp 是否第三方应用
     */
    suspend fun getAppList(filter: String, thirdApp: Boolean = false, target: IDevice? = device): List<AppInfo> {
        val thirdPostfix = if (thirdApp) " -3" else ""
        val postfix = if (filter.isEmpty()) "" else " | grep -E '$filter'"
        val command = "pm list packages -f $thirdPostfix$postfix"
        Log.d(TAG, command)
        val result = queryShell(command, target)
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

    internal suspend fun packagePaths(packageName: String, target: IDevice): List<String> =
        queryShell("pm path ${quoteShellArgument(packageName)}", target).lineSequence()
            .map(String::trim).filter { it.startsWith("package:/") }
            .map { it.removePrefix("package:") }.distinct().toList()

    /**
     * 获取文件大小并格式化为合适的单位
     * @param paths APK 文件路径
     * @return 格式化后的文件大小字符串（GB、MB或KB）
     */
    internal suspend fun getFileSize(paths: List<String>, target: IDevice): String {
        return try {
            if (paths.isEmpty()) return ""
            val arguments = paths.joinToString(" ", transform = ::quoteShellArgument)
            val command = "stat -c %s -- $arguments"
            val result = queryShell(command, target)
            val sizes = result.lineSequence().mapNotNull { it.trim().toLongOrNull() }.toList()
            if (sizes.isEmpty()) return ""
            val sizeInBytes = sizes.sum()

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
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            "Unknown"
        }
    }

    /**
     * 获取当前进程信息
     */
    suspend fun getProcessList(filter: String, target: IDevice? = device): List<ProcessInfo> {
        // 第一次尝试：使用 `top -b -n 1 -o <column>` 格式
        val postfix = if (filter.isEmpty()) "" else " | grep -E '$filter'"
        val command = topColumns.joinToString(" -o ", "top -b -n 1 -o ", postfix)
        Log.d(TAG, "command = $command")
        val result = queryShell(command, target)
        var processes = withContext(Dispatchers.Default) { parseTopOutput(result, topColumns) }

        // 如果第一次解析失败（可能是旧版 top），尝试通用 `top -n 1` 格式
        if (processes.isEmpty()) {
            val cmd = "top -n 1$postfix"
            val fallbackResult = queryShell(cmd, target)
            processes = withContext(Dispatchers.Default) {
                val fallbackColumns = fallbackResult.lineSequence()
                    .firstOrNull { it.trim().startsWith("PID") }
                    ?.trim()
                    ?.split(WHITESPACE_REGEX)
                    ?.map { column ->
                        when (column.lowercase()) {
                            "cpu%" -> "%cpu"
                            "uid" -> "user"
                            "rss" -> "res"
                            else -> column.lowercase()
                        }
                    } ?: topColumns
                parseTopOutput(fallbackResult, fallbackColumns)
            }
        }
        return processes
    }

    private fun parseTopOutput(output: String, columns: List<String>): List<ProcessInfo> {
        val lines = output.split("\n")
        var startIndex = 0
        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            if (trimmed.startsWith("PID") || trimmed.endsWith("%host")) {
                startIndex = i + 1
                break
            }
        }
        if (startIndex < lines.size && lines[startIndex].trim().startsWith("PID")) {
            startIndex += 1
        }
        if (startIndex >= lines.size) return emptyList()

        val pidIdx = columns.indexOf("pid")
        val userIdx = columns.indexOf("user")
        val cpuIdx = columns.indexOf("%cpu")
        val timeIdx = columns.indexOf("time+")
        val memIdx = columns.indexOf("%mem")
        val virtIdx = columns.indexOf("virt")
        val resIdx = columns.indexOf("res")
        val shrIdx = columns.indexOf("shr")
        val nameIdx = columns.indexOf("name")
        val argsIdx = columns.indexOf("args")

        val seenPids = HashSet<String>()
        val result = ArrayList<ProcessInfo>(lines.size - startIndex)
        for (i in startIndex until lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(WHITESPACE_REGEX)
            val pid = if (pidIdx >= 0) parts.getOrNull(pidIdx).orEmpty() else ""
            if (pid.toIntOrNull()?.let { it > 0 } != true || !seenPids.add(pid)) continue
            val args = if (argsIdx >= 0 && argsIdx < parts.size) {
                parts.subList(argsIdx, parts.size).joinToString(" ")
            } else ""
            if (args == "top -b -n 1") continue
            result.add(
                ProcessInfo(
                    pid = pid,
                    user = if (userIdx >= 0) parts.getOrNull(userIdx).orEmpty() else "",
                    cpu = if (cpuIdx >= 0) parts.getOrNull(cpuIdx).orEmpty() else "",
                    time = if (timeIdx >= 0) parts.getOrNull(timeIdx).orEmpty() else "",
                    mem = if (memIdx >= 0) parts.getOrNull(memIdx).orEmpty() else "",
                    virt = if (virtIdx >= 0) parts.getOrNull(virtIdx).orEmpty() else "",
                    res = if (resIdx >= 0) parts.getOrNull(resIdx).orEmpty() else "",
                    shr = if (shrIdx >= 0) parts.getOrNull(shrIdx).orEmpty() else "",
                    name = if (nameIdx >= 0) parts.getOrNull(nameIdx).orEmpty() else "",
                    args = args,
                )
            )
        }
        return result
    }

    fun shell(command: String, target: IDevice? = device) =
        target?.executeShellCommand(command, EmptyReceiver(), SHELL_TIMEOUT_MS, TimeUnit.MILLISECONDS)

    suspend fun queryShell(command: String, target: IDevice? = device): String {
        if (target == null) return ""
        return try {
            readShellOutput(target, command)
        } catch (exception: InterruptedException) {
            throw exception
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            currentCoroutineContext().ensureActive()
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

    internal fun checkedShellOutput(
        device: IDevice,
        command: String,
        timeoutMillis: Long,
        errorMessage: String = "ADB did not report successful completion",
        commandWrapper: (String) -> String = { it }
    ): String {
        val marker = "easyadb-exit-${UUID.randomUUID()}:"
        val wrapped = commandWrapper("$command; printf '\\n%s%d\\n' '$marker' \"\$?\"")
        val output = collectShellOutput(device, wrapped, timeoutMillis).trimEnd('\r', '\n')
        val status = output.lineSequence().lastOrNull()?.takeIf { it.startsWith(marker) }
            ?.removePrefix(marker)?.toIntOrNull()
        val commandOutput = output.substringBeforeLast("\n$marker").removeSuffix("\r")
        if (status != 0) {
            throw IOException(commandOutput.trimEnd().ifBlank { errorMessage })
        }
        return commandOutput
    }

    suspend fun grantPermission(packageName: String, permission: String, target: IDevice? = device) {
        val device = target ?: return
        val appOp = appOpForPermission(permission)
        val command = if (appOp != null) {
            "appops set ${quoteShellArgument(packageName)} ${quoteShellArgument(appOp)} allow"
        } else {
            "pm grant ${quoteShellArgument(packageName)} ${quoteShellArgument(permission)}"
        }
        val result = queryShell(command, device).trim()
        if (result.isNotBlank() && !result.equals("Success", ignoreCase = true)) {
            throw IOException(result)
        }
    }

    suspend fun revokePermission(packageName: String, permission: String, target: IDevice? = device) {
        val device = target ?: return
        val appOp = appOpForPermission(permission)
        val command = if (appOp != null) {
            "appops set ${quoteShellArgument(packageName)} ${quoteShellArgument(appOp)} ignore"
        } else {
            "pm revoke ${quoteShellArgument(packageName)} ${quoteShellArgument(permission)}"
        }
        val result = queryShell(command, device).trim()
        if (result.isNotBlank() && !result.equals("Success", ignoreCase = true)) {
            throw IOException(result)
        }
    }

    internal suspend fun readShellOutput(
        device: IDevice,
        command: String,
        timeoutMillis: Long = SHELL_TIMEOUT_MS
    ): String = runInterruptible(Dispatchers.IO) {
        collectShellOutput(device, command, timeoutMillis).replace("\r\n", "\n").trimEnd('\r', '\n')
    }

    internal suspend fun readShellBytes(
        device: IDevice,
        command: String,
        maxBytes: Int,
        timeoutMillis: Long = SHELL_TIMEOUT_MS
    ): ByteArray = runInterruptible(Dispatchers.IO) {
        collectShellBytes(device, command, timeoutMillis, maxBytes)
    }

    internal fun collectShellOutput(device: IDevice, command: String, timeoutMillis: Long): String =
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(collectShellBytes(device, command, timeoutMillis))).toString()

    private fun collectShellBytes(
        device: IDevice, command: String, timeoutMillis: Long, maxBytes: Int = Int.MAX_VALUE
    ): ByteArray {
        val output = ByteArrayOutputStream()
        var limitReached = false
        val receiver = object : IShellOutputReceiver {
            override fun isCancelled() = limitReached || Thread.currentThread().isInterrupted
            override fun addOutput(data: ByteArray, offset: Int, length: Int) {
                if (length > maxBytes - output.size()) limitReached = true
                if (!limitReached) output.write(data, offset, length)
            }
            override fun flush() = Unit
        }
        device.executeShellCommand(command, receiver, timeoutMillis, timeoutMillis, TimeUnit.MILLISECONDS)
        if (limitReached) throw IOException("ADB metadata exceeds the read limit")
        return output.toByteArray()
    }
}

internal fun quoteShellArgument(value: String): String = "'${value.replace("'", "'\\''")}'"

sealed interface TcpIpPortStatus {
    data class Enabled(val port: Int) : TcpIpPortStatus
    data object Disabled : TcpIpPortStatus
    data object Unknown : TcpIpPortStatus
}

internal fun parseTcpIpPortStatus(output: String): TcpIpPortStatus {
    var serviceValue: String? = null
    var persistValue: String? = null
    for (line in output.lineSequence()) {
        when {
            line.startsWith("service=") -> serviceValue = line.removePrefix("service=").trim()
            line.startsWith("persist=") -> persistValue = line.removePrefix("persist=").trim()
        }
    }
    val service = serviceValue ?: return TcpIpPortStatus.Unknown
    if (service.isNotEmpty()) {
        val port = service.toIntOrNull()?.takeIf { it in 1..65535 }
        return if (port != null) TcpIpPortStatus.Enabled(port) else TcpIpPortStatus.Disabled
    }
    val persistPort = persistValue?.toIntOrNull()?.takeIf { it in 1..65535 }
    return if (persistPort != null) TcpIpPortStatus.Enabled(persistPort) else TcpIpPortStatus.Disabled
}
