package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import java.io.IOException

private const val ACTIVITY_DUMP_TIMEOUT_MS = 12_000L
private const val ACTIVITY_DUMP_MAX_BYTES = 8 * 1024 * 1024

private val FOCUSED_APP_COMPONENT = Regex("""mFocusedApp=.*?([A-Za-z][\w.]*/[\w.$]+)""")
private val CURRENT_FOCUS_COMPONENT = Regex("""mCurrentFocus=.*?([A-Za-z][\w.]*/[\w.$]+)""")

/**
 * 从 WindowManager 状态读取真正聚焦的 Activity，并可按组件读取其 View Hierarchy。
 * 焦点分裂场景中 mFocusedApp 与 mCurrentFocus 可能指向不同 Activity，因此优先采用前者。
 */
internal object UiHierarchyActivitySource {
    suspend fun findFocusedAppActivity(device: IDevice): String {
        val displays = DeviceOperate.queryShell("dumpsys window displays", device)
        parseFocusComponent(displays).takeIf(String::isNotBlank)?.let { return it }
        val filtered = DeviceOperate.queryShell(
            """dumpsys window | grep -E "mFocusedApp|mCurrentFocus"""",
            device
        )
        return parseFocusComponent(filtered)
    }

    suspend fun dumpActivityViewHierarchy(device: IDevice, component: String?): String {
        val target = component?.trim().orEmpty()
        if (target.isNotEmpty()) {
            val primary = readActivityDump(device, "dumpsys activity ${quoteShellArgument(target)}")
            if (primary.contains("View Hierarchy:")) return primary
        }
        val top = readActivityDump(device, "dumpsys activity top")
        if (top.contains("View Hierarchy:")) return top
        throw IOException("dumpsys activity did not return View Hierarchy")
    }

    internal fun parseFocusComponent(output: String): String {
        FOCUSED_APP_COMPONENT.find(output)?.groupValues?.get(1)?.let { return it }
        return CURRENT_FOCUS_COMPONENT.find(output)?.groupValues?.get(1).orEmpty()
    }

    private suspend fun readActivityDump(device: IDevice, command: String): String {
        // 单条 dumpsys 输出可能较慢，使用 12 秒边界和 8MB 读取上限；
        // 指定组件无 View Hierarchy 时由调用流程继续尝试 top。
        return try {
            String(
                DeviceOperate.readShellBytes(
                    device,
                    command,
                    ACTIVITY_DUMP_MAX_BYTES,
                    ACTIVITY_DUMP_TIMEOUT_MS
                ),
                Charsets.UTF_8
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            ""
        }
    }
}
