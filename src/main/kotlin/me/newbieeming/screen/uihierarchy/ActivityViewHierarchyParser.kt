package me.newbieeming.screen.uihierarchy

private val ACTIVITY_HEADER = Regex("""^\s*ACTIVITY\s+(\S+)""")
private val VIEW_BOUNDS = Regex("""(-?\d+),(-?\d+)-(-?\d+),(-?\d+)""")
private val VIEW_FLAGS = Regex("""(?:^|\s)([VGI][A-Z.]{7,8})(?=\s|$)""")
private val VIEW_STATE = Regex("""(?:^|\s)([RFSPpHATID.]{3,8})(?=\s|$)""")
private val VIEW_ID = Regex("""#([0-9a-fA-F]+)(?:\s+([^\s}]+))?""")
private val CLASS_NAME = Regex("""^[A-Za-z_][\w.$]*$""")

internal data class ActivityViewHierarchy(
    val window: UiHierarchyWindow,
    val root: UiHierarchyNode
)

internal data class ComponentKey(
    val packageName: String,
    val className: String
)

private data class ActivityBlock(
    val component: ComponentKey,
    val nodeStart: Int,
    val nodeEnd: Int
)

private data class RawViewNode(
    val indent: Int,
    val className: String,
    val flags: String,
    val state: String,
    val localBounds: UiBounds,
    val resourceId: String
) {
    val visible: Boolean get() = flags.startsWith("V")
}

private class MutableViewNode(
    val raw: RawViewNode,
    val absoluteBounds: UiBounds,
    val children: MutableList<MutableViewNode> = mutableListOf()
)

private data class ViewStackEntry(
    val indent: Int,
    val node: MutableViewNode
)

/**
 * 解析 dumpsys activity 的缩进 View 树。
 * 所有 bounds 都按父节点屏幕原点累加，GONE/INVISIBLE 节点连同子树一起跳过。
 */
internal fun parseActivityViewHierarchy(
    output: String,
    component: String? = null
): ActivityViewHierarchy? {
    val target = component?.let { normalizeComponent(it) ?: return null }
    val lines = output.replace("\r\n", "\n").lines()
    return findActivityBlocks(lines).asReversed().firstNotNullOfOrNull { block ->
        if (target != null && block.component != target) return@firstNotNullOfOrNull null
        parseActivityBlock(lines, block)
    }
}

private fun findActivityBlocks(lines: List<String>): List<ActivityBlock> {
    val blocks = ArrayList<ActivityBlock>()
    var index = 0
    while (index < lines.size) {
        val component = ACTIVITY_HEADER.find(lines[index])
            ?.groupValues
            ?.get(1)
            ?.let(::normalizeComponent)
        if (component == null) {
            index++
            continue
        }
        var end = index + 1
        while (end < lines.size && ACTIVITY_HEADER.find(lines[end]) == null) {
            end++
        }
        var hierarchyLine = -1
        for (lineIndex in index + 1 until end) {
            if (lines[lineIndex].trim() == "View Hierarchy:") {
                hierarchyLine = lineIndex
            }
        }
        if (hierarchyLine >= 0) {
            blocks += ActivityBlock(component, hierarchyLine + 1, end)
        }
        index = end
    }
    return blocks
}

private fun parseActivityBlock(
    lines: List<String>,
    block: ActivityBlock
): ActivityViewHierarchy? {
    val rawNodes = ArrayList<RawViewNode>()
    var started = false
    for (lineIndex in block.nodeStart until block.nodeEnd) {
        val line = lines[lineIndex]
        if (line.isBlank()) continue
        val node = parseViewNodeLine(line, block.component.packageName)
        if (node == null) {
            if (started) break
            continue
        }
        rawNodes += node
        started = true
    }
    if (rawNodes.isEmpty()) return null

    val visibleRoots = buildVisibleNodes(rawNodes)
    val root = visibleRoots.firstOrNull() ?: return null
    val shortActivity = block.component.className
        .substringAfterLast('.')
        .substringAfterLast('$')
        .ifBlank { block.component.className }
    val window = UiHierarchyWindow(
        id = "dumpsys-0",
        title = "$shortActivity (dumpsys)",
        type = "application",
        layer = 0,
        active = true,
        focused = true,
        bounds = root.absoluteBounds,
        source = "dumpsys activity"
    )
    return ActivityViewHierarchy(
        window = window,
        root = root.toUiHierarchyNode(
            id = "d0/0",
            parentId = null,
            index = 0,
            depth = 0,
            packageName = block.component.packageName,
            window = window
        )
    )
}

private fun parseViewNodeLine(
    line: String,
    packageName: String
): RawViewNode? {
    val trimmed = line.trim()
    val open = trimmed.indexOf('{')
    val close = trimmed.indexOf('}')
    if (open <= 0 || close <= open) return null
    val className = trimmed.substring(0, open)
    if (!CLASS_NAME.matches(className)) return null
    if (close != trimmed.lastIndex &&
        !(className.endsWith("DecorView") && trimmed[close + 1] == '[' && trimmed.endsWith(']'))
    ) return null
    val body = trimmed.substring(open + 1, close)
    val boundsMatch = VIEW_BOUNDS.find(body) ?: return null
    val localBounds = UiBounds(
        left = boundsMatch.groupValues[1].toInt(),
        top = boundsMatch.groupValues[2].toInt(),
        right = boundsMatch.groupValues[3].toInt(),
        bottom = boundsMatch.groupValues[4].toInt()
    )
    val flagsMatch = VIEW_FLAGS.find(body)
    val flags = flagsMatch?.groupValues?.get(1).orEmpty()
    val stateBody = if (flagsMatch != null) {
        body.substring(flagsMatch.range.last + 1)
    } else {
        body
    }
    val state = VIEW_STATE.find(stateBody)?.groupValues?.get(1).orEmpty()
    return RawViewNode(
        indent = indentWidth(line),
        className = className,
        flags = flags,
        state = state,
        localBounds = localBounds,
        resourceId = parseResourceId(body, packageName)
    )
}

private fun parseResourceId(body: String, packageName: String): String {
    val match = VIEW_ID.find(body) ?: return ""
    val hex = match.groupValues[1]
    val name = match.groupValues[2].takeIf(String::isNotBlank) ?: return "#$hex"
    return if (name.startsWith("app:id/")) {
        "$packageName:id/${name.removePrefix("app:id/")}"
    } else {
        name
    }
}

private fun buildVisibleNodes(rawNodes: List<RawViewNode>): List<MutableViewNode> {
    val roots = ArrayList<MutableViewNode>()
    val stack = ArrayDeque<ViewStackEntry>()
    var hiddenIndent: Int? = null

    for (raw in rawNodes) {
        val hidden = hiddenIndent
        if (hidden != null) {
            if (raw.indent > hidden) continue
            hiddenIndent = null
        }
        if (!raw.visible) {
            // 只记录不可见根节点的缩进，所有更深行都属于被过滤的子树。
            hiddenIndent = raw.indent
            continue
        }
        while (stack.isNotEmpty() && stack.last().indent >= raw.indent) {
            stack.removeLast()
        }
        val parent = stack.lastOrNull()?.node
        val parentLeft = parent?.absoluteBounds?.left ?: 0
        val parentTop = parent?.absoluteBounds?.top ?: 0
        val absoluteBounds = UiBounds(
            left = parentLeft + raw.localBounds.left,
            top = parentTop + raw.localBounds.top,
            right = parentLeft + raw.localBounds.right,
            bottom = parentTop + raw.localBounds.bottom
        )
        val node = MutableViewNode(raw, absoluteBounds)
        if (parent == null) {
            roots += node
        } else {
            parent.children += node
        }
        stack.addLast(ViewStackEntry(raw.indent, node))
    }
    return roots
}

private fun MutableViewNode.toUiHierarchyNode(
    id: String,
    parentId: String?,
    index: Int,
    depth: Int,
    packageName: String,
    window: UiHierarchyWindow
): UiHierarchyNode {
    val flags = raw.flags
    val state = raw.state
    return UiHierarchyNode(
        id = id,
        parentId = parentId,
        depth = depth,
        index = index,
        className = raw.className,
        shortClassName = shortClassName(raw.className),
        resourceId = raw.resourceId,
        shortResourceId = raw.resourceId.substringAfterLast('/'),
        text = "",
        contentDesc = "",
        packageName = packageName,
        bounds = absoluteBounds,
        rawBounds = absoluteBounds.formatRaw(),
        clickable = flags.getOrNull(6) == 'C',
        enabled = flags.getOrNull(2) == 'E',
        focusable = flags.getOrNull(1) == 'F',
        focused = state.contains('F'),
        selected = state.contains('S'),
        checked = false,
        checkable = false,
        scrollable = flags.getOrNull(4) == 'H' || flags.getOrNull(5) == 'V',
        longClickable = flags.getOrNull(7) == 'L',
        password = false,
        children = children.mapIndexed { childIndex, child ->
            child.toUiHierarchyNode(
                id = "$id/$childIndex",
                parentId = id,
                index = childIndex,
                depth = depth + 1,
                packageName = packageName,
                window = window
            )
        },
        windowLayer = window.layer,
        windowTitle = window.title,
        source = window.source,
        windowType = window.type
    )
}

internal fun UiHierarchyTree.containsActivity(component: String): Boolean {
    val target = normalizeComponent(component) ?: return false
    if (windows.isEmpty()) return roots.any { it.packageName == target.packageName }
    val pairs = windows.zip(roots)
    val maxAppArea = pairs
        .filter { (window, _) -> window.type in applicationWindowTypes }
        .maxOfOrNull { (window, root) -> maxOf(window.bounds.area, root.bounds.area) }
        ?: 0L
    return pairs.any { (window, root) ->
        if (window.type !in applicationWindowTypes) return@any false
        // WindowManager 使用组件全名，UiAutomation 通常只提供应用标题。
        val namedActivity = normalizeComponent(window.title)
        if (namedActivity != null) return@any namedActivity == target
        if (root.packageName != target.packageName) return@any false
        // 同包无标题且非焦点的小悬浮窗（例如悬浮球）不能代表目标 Activity 已存在。
        window.title.isNotBlank() ||
            window.active ||
            window.focused ||
            maxAppArea == 0L ||
            maxOf(window.bounds.area, root.bounds.area) * 2 >= maxAppArea
    }
}

private val WHITESPACE = Regex("""\s+""")

internal fun normalizeComponent(raw: String): ComponentKey? {
    val token = raw.trim().split(WHITESPACE).firstOrNull { '/' in it } ?: return null
    val slash = token.indexOf('/')
    if (slash <= 0 || slash == token.lastIndex) return null
    val packageName = token.substring(0, slash)
    val rawClass = token.substring(slash + 1)
    val className = if (rawClass.startsWith(".")) packageName + rawClass else rawClass
    return ComponentKey(packageName, className)
}

private fun indentWidth(line: String): Int =
    line.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4 else 1 }
