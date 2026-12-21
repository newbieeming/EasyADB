package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

enum class UiHierarchyCaptureSource {
    UiAutomationAgent,
    UiAutomatorDump
}

data class UiHierarchyDumpResult(
    val xml: String,
    val source: UiHierarchyCaptureSource
)

/**
 * UI 层级捕获入口：优先通过临时 app_process 与 UiAutomation 读取多窗口，
 * 隐藏接口不兼容或设备限制执行时回退到 uiautomator dump。
 */
object UiHierarchyCapture {
    private const val TAG = "UiHierarchyCapture"
    private const val AGENT_RESOURCE = "/agent/ui-hierarchy-agent.dex"
    private const val REMOTE_AGENT_DEX = "/data/local/tmp/easyadb_ui_agent.dex"
    private const val REMOTE_DUMP_XML = "/data/local/tmp/easyadb_ui_hierarchy.xml"
    private const val AGENT_COMMAND =
        "CLASSPATH=$REMOTE_AGENT_DEX app_process /data/local/tmp me.newbieeming.uiagent.UiHierarchyAgent"
    private const val AGENT_TIMEOUT_MS = 12_000L
    private const val MAX_XML_BYTES = 8 * 1024 * 1024

    suspend fun capture(device: IDevice): UiHierarchyDumpResult {
        val agentFailure = try {
            return UiHierarchyDumpResult(
                xml = captureWithAgent(device),
                source = UiHierarchyCaptureSource.UiAutomationAgent
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            exception
        }
        Log.w(
            TAG,
            "UiAutomation agent capture failed: " +
                (agentFailure.message?.takeIf(String::isNotBlank) ?: agentFailure.javaClass.simpleName)
        )
        return UiHierarchyDumpResult(
            xml = captureWithUiAutomator(device),
            source = UiHierarchyCaptureSource.UiAutomatorDump
        )
    }

    private suspend fun captureWithAgent(device: IDevice): String {
        // DEX 以临时文件形式上传，设备端与本地副本都在 finally 中删除。
        var localDex: File? = null
        try {
            val dexFile = withContext(Dispatchers.IO) {
                File.createTempFile("easyadb-ui-agent-", ".dex")
            }
            localDex = dexFile
            withContext(Dispatchers.IO) {
                val input = UiHierarchyCapture::class.java.getResourceAsStream(AGENT_RESOURCE)
                    ?: throw IOException("Missing packaged UI hierarchy agent")
                input.use { source ->
                    dexFile.outputStream().use(source::copyTo)
                }
            }
            runInterruptible(Dispatchers.IO) {
                device.pushFile(dexFile.absolutePath, REMOTE_AGENT_DEX)
            }
            val output = String(
                DeviceOperate.readShellBytes(
                    device,
                    AGENT_COMMAND,
                    MAX_XML_BYTES,
                    AGENT_TIMEOUT_MS
                ),
                Charsets.UTF_8
            )
            return extractAgentXml(output)
        } finally {
            localDex?.delete()
            withContext(NonCancellable) {
                runCatching {
                    DeviceOperate.readShellOutput(device, "rm -f $REMOTE_AGENT_DEX")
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

    private suspend fun captureWithUiAutomator(device: IDevice): String {
        // 页面未空闲时 dump 可能失败，按原有流程重试 --compressed 并清理临时 XML。
        val cleanupCommand = "rm -f $REMOTE_DUMP_XML"
        var lastFailure = "uiautomator did not return a UI hierarchy"
        try {
            for (attempt in 0..2) {
                if (attempt > 0) delay(350L)
                try {
                    DeviceOperate.readShellOutput(device, cleanupCommand)
                    val compressed = if (attempt == 0) "" else " --compressed"
                    val dumpOutput = DeviceOperate.readShellOutput(
                        device,
                        "uiautomator dump$compressed $REMOTE_DUMP_XML"
                    )
                    val failed = listOf("ERROR", "could not get idle state", "null root node")
                        .any { dumpOutput.contains(it, ignoreCase = true) }
                    if (failed) {
                        lastFailure = dumpOutput.trim().ifBlank { "uiautomator dump failed" }
                        continue
                    }
                    val xml = String(
                        DeviceOperate.readShellBytes(device, "cat $REMOTE_DUMP_XML", MAX_XML_BYTES),
                        Charsets.UTF_8
                    ).trim()
                    if (xml.contains("<hierarchy") && xml.contains("<node")) return xml
                    lastFailure = "uiautomator returned empty XML"
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: IOException) {
                    lastFailure = exception.message?.takeIf(String::isNotBlank)
                        ?: "uiautomator dump failed"
                }
            }
            throw IOException("Unable to capture UI hierarchy: $lastFailure")
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    DeviceOperate.readShellOutput(device, cleanupCommand)
                }
            }
        }
    }
}
