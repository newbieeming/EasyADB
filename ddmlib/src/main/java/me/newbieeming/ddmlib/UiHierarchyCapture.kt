package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

object UiHierarchyCapture {
    private const val AGENT_RESOURCE = "/agent/ui-hierarchy-agent.dex"
    private const val AGENT_TIMEOUT_MS = 12_000L
    private const val CLEANUP_TIMEOUT_MS = 2_000L
    private const val MAX_XML_BYTES = 8 * 1024 * 1024

    suspend fun capture(device: IDevice): String {
        // 超时后用户可以立即重试，每次只清理本次上传的文件。
        val dexFile = withContext(Dispatchers.IO) {
            File.createTempFile("easyadb-ui-agent-", ".dex")
        }
        val remoteDex = "/data/local/tmp/${dexFile.name}"
        try {
            withContext(Dispatchers.IO) {
                val input = UiHierarchyCapture::class.java.getResourceAsStream(AGENT_RESOURCE)
                    ?: throw IOException("Missing packaged UI hierarchy agent")
                input.use { source ->
                    dexFile.outputStream().use(source::copyTo)
                }
            }
            runInterruptible(Dispatchers.IO) {
                device.pushFile(dexFile.absolutePath, remoteDex)
            }
            val output = String(
                DeviceOperate.readShellBytes(
                    device,
                    "CLASSPATH=$remoteDex app_process /data/local/tmp me.newbieeming.uiagent.UiHierarchyAgent",
                    MAX_XML_BYTES,
                    AGENT_TIMEOUT_MS
                ),
                Charsets.UTF_8
            )
            return extractAgentXml(output)
        } finally {
            dexFile.delete()
            withContext(NonCancellable) {
                runCatching {
                    // 设备断开或挂死时限制清理耗时，避免长期占用 IO 线程。
                    DeviceOperate.readShellOutput(device, "rm -f $remoteDex", CLEANUP_TIMEOUT_MS)
                }
            }
        }
    }

    private fun extractAgentXml(output: String): String {
        // adb shell 合并标准错误与标准输出，ART 提示可能出现在 XML 前面，
        // 因此从 XML 起点截取到 hierarchy 根节点结束。
        val hierarchyStart = output.indexOf("<hierarchy")
        if (hierarchyStart < 0) {
            throw IOException("UiAutomation agent did not return hierarchy XML")
        }
        val declarationStart = output.lastIndexOf("<?xml", hierarchyStart)
        val start = if (declarationStart >= 0) declarationStart else hierarchyStart
        val closingTag = "</hierarchy>"
        val closingStart = output.indexOf(closingTag, hierarchyStart)
        val xml = if (closingStart >= 0) {
            output.substring(start, closingStart + closingTag.length)
        } else {
            output.substring(start).trimEnd()
        }
        if (!xml.contains("<hierarchy") || !xml.contains("<node")) {
            throw IOException("UiAutomation agent returned incomplete hierarchy XML")
        }
        return xml
    }
}
