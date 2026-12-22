package me.newbieeming.screen.uihierarchy

private val HIDDEN_VISIBILITIES = setOf("GONE", "INVISIBLE", "4", "8")
private const val VIEW_FLAG_LONG_CLICKABLE = 0x00200000
private const val VIEW_FLAG_SCROLLBARS = 0x00000300

private class ViewFrame(
    val indent: Int,
    val node: UiHierarchyNode,
    val children: MutableList<UiHierarchyNode>
)

/** ViewDebug.dump 的属性以 UTF-16 字符数标记长度，文字中允许包含空格、等号和逗号。 */
private fun debugProperties(line: String, start: Int): Map<String, String> = buildMap {
    var cursor = start
    while (cursor < line.length) {
        val equals = line.indexOf('=', cursor)
        if (equals < 0) break
        val comma = line.indexOf(',', equals + 1)
        if (comma < 0) break
        val length = line.substring(equals + 1, comma).toIntOrNull() ?: break
        if (length !in 0 until line.length - comma) break
        val end = comma + 1 + length
        val value = line.substring(comma + 1, end)
        if (value != "null") {
            put(line.substring(cursor, equals).substringAfter(':').removeSuffix("()"), value)
        }
        cursor = end + 1
    }
}

internal fun parseViewDebug(title: String, dump: String, prefix: String): WindowView? {
    val stack = ArrayDeque<ViewFrame>()
    var root: WindowView? = null
    var hiddenIndent: Int? = null
    for (line in dump.splitToSequence('\n')) {
        if (line == "DONE.") break
        val indent = line.indexOfFirst { it != ' ' }
        if (indent < 0) continue
        val hidden = hiddenIndent
        if (hidden != null) {
            if (indent > hidden) continue
            hiddenIndent = null
        }
        val headerEnd = line.indexOf(' ', indent)
        if (headerEnd <= indent) continue
        val at = line.indexOf('@', indent)
        if (at <= indent || at >= headerEnd) continue
        val viewHash = line.substring(at + 1, headerEnd).toUIntOrNull(16) ?: continue
        val name = line.substring(indent, at)
        val properties = debugProperties(line, headerEnd + 1)
        if (properties["getVisibility"] in HIDDEN_VISIBILITIES) {
            hiddenIndent = indent
            continue
        }
        while (stack.isNotEmpty() && stack.last().indent >= indent) stack.removeLast()
        val parent = stack.lastOrNull()
        val parentNode = parent?.node
        val index = parent?.children?.size ?: 0
        val id = "${parentNode?.id ?: prefix}/$index"
        fun number(key: String) = properties[key]?.toIntOrNull() ?: 0
        val x = number("getLocationOnScreen_x")
        val y = number("getLocationOnScreen_y")
        val bounds = UiBounds(x, y, x + number("getWidth"), y + number("getHeight"))
        val resource = properties["mID"].orEmpty().removePrefix("NO_ID")
        val viewFlags = properties["mViewFlags"]?.removePrefix("0x")?.toUIntOrNull(16)?.toInt() ?: 0
        val password = properties["isPassword"].toBoolean() ||
            isPasswordInput(properties["getInputType"] ?: properties["mInputType"])
        val children = mutableListOf<UiHierarchyNode>()
        val node = UiHierarchyNode(
            id = id, parentId = parentNode?.id, depth = parentNode?.depth?.plus(1) ?: 0, index = index,
            className = name, shortClassName = shortClassName(name),
            resourceId = resource, shortResourceId = resource.substringAfterLast('/'),
            text = properties["mText"].maskPassword(password),
            contentDesc = properties["getContentDescription"].maskPassword(password),
            packageName = "", bounds = bounds, rawBounds = bounds.formatRaw(),
            clickable = properties["isClickable"].toBoolean(), enabled = properties["isEnabled"].toBoolean(),
            focusable = properties["isFocusable"].toBoolean(), focused = properties["isFocused"].toBoolean(),
            selected = properties["isSelected"].toBoolean(), checked = properties["isChecked"].toBoolean(),
            checkable = "isChecked" in properties,
            scrollable = (viewFlags and VIEW_FLAG_SCROLLBARS) != 0,
            longClickable = (viewFlags and VIEW_FLAG_LONG_CLICKABLE) != 0, password = password,
            children = children, source = "ViewDebug"
        )
        if (parent == null) root = WindowView(title, viewHash.toInt(), node)
        parent?.children?.add(node)
        stack.addLast(ViewFrame(indent, node, children))
    }
    return root
}
