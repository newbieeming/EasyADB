package me.newbieeming.screen.uihierarchy

import com.android.ddmlib.IDevice
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.Log
import me.newbieeming.ddmlib.WindowViewCapture

private val windowHeader = Regex("""(?m)^\s*Window #\d+ Window\{([\da-f]+) u\d+ (.*?)\}:""")
private val sessionPid = Regex("""mSession=Session\{\S+\s+(\d+):""")
private val owner = Regex("""mOwnerUid=(\d+).*?\bpackage=(\S+)""")
private val windowKind = Regex("""\bty=(\w+)""")
private val windowFrame = Regex("""\bmFrame=(\[-?\d+,-?\d+]\[-?\d+,-?\d+])""")

internal data class WindowInfo(
    val token: String, val title: String, val layer: Int, val type: String, val bounds: UiBounds,
    val packageName: String, val pid: Int?, val app: Boolean, val touchable: Boolean
)

internal fun windowInfo(dump: String): List<WindowInfo> {
    val headers = windowHeader.findAll(dump).toList()
    return headers.mapIndexedNotNull { index, match ->
        val block = dump.substring(match.range.last + 1, headers.getOrNull(index + 1)?.range?.first ?: dump.length)
        if ("isOnScreen=false" in block || "mHasSurface=false" in block) return@mapIndexedNotNull null
        val pkg = owner.find(block)?.groupValues
        WindowInfo(
            token = match.groupValues[1], title = match.groupValues[2],
            layer = headers.size - index, type = windowKind.find(block)?.groupValues?.get(1).orEmpty(),
            bounds = windowFrame.find(block)?.groupValues?.get(1)?.let(::parseBounds) ?: UiBounds.Zero,
            packageName = pkg?.get(2).orEmpty(),
            pid = sessionPid.find(block)?.groupValues?.get(1)?.toIntOrNull(),
            app = (pkg?.get(1)?.toIntOrNull() ?: 0) % 100000 >= 10000,
            touchable = "NOT_TOUCHABLE" !in block
        )
    }
}

internal fun matchPrimaryWindows(
    windows: List<WindowInfo>,
    remaining: MutableList<Pair<UiHierarchyWindow, UiHierarchyNode>>,
    encoded: Map<String, WindowView>
): Map<WindowInfo, Pair<UiHierarchyWindow, UiHierarchyNode>> = buildMap {
    // WindowManager 从上到下列出窗口。先为标题一致的窗口保留对应节点，再按同一方向匹配同包窗口。
    remaining.sortByDescending { it.first.layer }
    for (requireTitle in listOf(true, false)) {
        for (info in windows) {
            if (info in this) continue
            val match = remaining.firstOrNull { (window, root) ->
                val knownOwners = info.packageName.isNotBlank() && root.packageName.isNotBlank()
                if (knownOwners && root.packageName != info.packageName) return@firstOrNull false
                if ((requireTitle || !knownOwners) && (info.title.isBlank() || window.title != info.title)) {
                    return@firstOrNull false
                }
                (info.bounds.area > 0 && window.bounds == info.bounds) ||
                    (root.hasValidBounds && root.bounds == encoded[info.token]?.root?.bounds)
            } ?: continue
            remaining.remove(match)
            put(info, match)
        }
    }
}

private suspend inline fun <T> optionalCapture(stage: String, block: () -> T): T? = try {
    block()
} catch (error: Exception) {
    currentCoroutineContext().ensureActive()
    Log.w("WindowViewCapture", "$stage failed: $error")
    null
}

internal suspend fun captureEnhancedWindows(
    device: IDevice, primary: UiHierarchyTree?, focusedActivity: String
): UiHierarchyTree? {
    val windows = windowInfo(DeviceOperate.queryShell("dumpsys window windows", device))
    val encoded = optionalCapture("dump-visible-window-views") { decodeWindowViews(WindowViewCapture.visibleWindows(device)) }
        .orEmpty().associateBy { it.title.substringBefore(' ') }
    val remaining = primary?.windows.orEmpty().zip(primary?.roots.orEmpty()).toMutableList()
    val matches = matchPrimaryWindows(windows, remaining, encoded)
    val results = mutableListOf<Pair<UiHierarchyWindow, UiHierarchyNode>>()
    val missing = linkedMapOf<WindowInfo, WindowView?>()
    for (info in windows) {
        // ZIP 条目使用 WindowState 编号，同一包名下可同时存在多个同名悬浮窗。
        val view = encoded[info.token]
        val match = matches[info]
        if (match == null) {
            if (view != null || info.bounds.area > 0) missing[info] = view
            continue
        }
        val window = match.first.copy(layer = info.layer)
        results += window to match.second.withWindow(window, info)
    }
    // 所有进程共享一次查询和一次属性导出的时间，超时后保留已经读到的窗口。
    withTimeoutOrNull(6_500L) { supplementViewProperties(device, missing) }
        ?: Log.w("WindowViewCapture", "JDWP property capture timed out after 6500 ms")
    for ((info, view) in missing) {
        val root = view?.root ?: continue
        val focused = info.title == focusedActivity
        val window = UiHierarchyWindow(
            id = "wm-${info.token}", title = info.title, type = info.type, layer = info.layer,
            active = focused, focused = focused, bounds = root.bounds, source = root.source
        )
        results += window to root.withWindow(window, info)
    }
    results += remaining
    if (results.isEmpty()) return null
    return UiHierarchyTree(results.map { it.second }, results.map { it.first })
}

private suspend fun supplementViewProperties(device: IDevice, missing: MutableMap<WindowInfo, WindowView?>) {
    val targets = missing.keys.filter { info ->
        info.app && info.bounds.area > 0 && missing[info]?.root?.text.isNullOrEmpty()
    }.groupBy { it.pid }
    if (targets.keys.none { it != null }) return
    val pids = optionalCapture("track-jdwp") { WindowViewCapture.debuggablePids(device) } ?: return
    for ((pid, group) in targets) {
        if (pid == null || pid !in pids) continue
        val dumps = optionalCapture("jdwp:$pid") {
            WindowViewCapture.viewProperties(device, pid, group.mapTo(mutableSetOf()) { it.title })
        } ?: continue
        val available = dumps.entries.mapIndexedNotNullTo(mutableListOf()) { i, entry ->
            parseViewDebug(entry.key.substringBeforeLast('/'), entry.value, "debug$pid-$i")
        }
        for (info in group) {
            val hash = missing[info]?.hash
            val candidates = available.filter { it.title == info.title }
            val debug = candidates.singleOrNull { hash != null && it.hash == hash }
                ?: candidates.singleOrNull { it.root.bounds == info.bounds }
                ?: continue
            if (!debug.root.hasValidBounds) continue
            available.remove(debug)
            missing[info] = debug
        }
    }
}

private fun UiHierarchyNode.withWindow(window: UiHierarchyWindow, info: WindowInfo): UiHierarchyNode =
    copy(
        windowTouchable = info.touchable, windowPid = info.pid, windowType = info.type, windowTitle = window.title,
        windowLayer = window.layer, packageName = packageName.ifBlank { info.packageName },
        children = children.map { it.withWindow(window, info) }
    )
