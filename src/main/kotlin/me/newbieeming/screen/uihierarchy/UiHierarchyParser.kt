package me.newbieeming.screen.uihierarchy

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

private val BOUNDS_PATTERN =
    Regex("""\[\s*(-?\d+)\s*,\s*(-?\d+)\s*]\s*\[\s*(-?\d+)\s*,\s*(-?\d+)\s*]""")

fun parseUiHierarchyXml(xml: String): UiHierarchyTree {
    val factory = DocumentBuilderFactory.newInstance()
    factory.isNamespaceAware = false
    factory.isXIncludeAware = false
    factory.isExpandEntityReferences = false
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)

    val document = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
    val documentRoot = document.documentElement
    val childElements = documentRoot.childElements()
    val windowElements = childElements.filter { it.tagName == "window" }
    if (windowElements.isNotEmpty()) {
        // B1 代理输出 window 包装，系统 uiautomator 输出根 node，两种结构共用节点解析。
        val windows = ArrayList<UiHierarchyWindow>()
        val roots = ArrayList<UiHierarchyNode>()
        windowElements.forEach { element ->
            val rootElement = element.childElements().firstOrNull { it.tagName == "node" }
                ?: return@forEach
            val rawBounds = element.getAttribute("bounds").orEmpty()
            val window = UiHierarchyWindow(
                id = element.getAttribute("id").orEmpty().ifBlank { windows.size.toString() },
                title = element.getAttribute("title").orEmpty(),
                type = element.getAttribute("type").orEmpty().ifBlank { "unknown" },
                layer = element.getAttribute("layer").toIntOrNull() ?: 0,
                active = element.flag("active"),
                focused = element.flag("focused"),
                bounds = parseBounds(rawBounds) ?: UiBounds.Zero
            )
            val windowIndex = windows.size
            windows += window
            roots += parseNode(
                element = rootElement,
                id = "w$windowIndex/0",
                parentId = null,
                depth = 0,
                childIndex = 0,
                windowLayer = window.layer,
                windowTitle = window.title,
                windowType = window.type
            )
        }
        return UiHierarchyTree(roots = roots, windows = windows)
    }

    val rootElements = if (documentRoot.tagName == "node") {
        listOf(documentRoot)
    } else {
        childElements.filter { it.tagName == "node" }
    }
    return UiHierarchyTree(
        roots = rootElements.mapIndexed { index, element ->
            parseNode(
                element = element,
                id = index.toString(),
                parentId = null,
                depth = 0,
                childIndex = index,
                windowLayer = 0,
                windowTitle = ""
            )
        }
    )
}

private fun Element.childElements(): List<Element> {
    val result = ArrayList<Element>()
    for (index in 0 until childNodes.length) {
        val child = childNodes.item(index)
        if (child is Element) result += child
    }
    return result
}

private fun parseNode(
    element: Element,
    id: String,
    parentId: String?,
    depth: Int,
    childIndex: Int,
    windowLayer: Int,
    windowTitle: String,
    windowType: String = ""
): UiHierarchyNode {
    val displayIndex = element.getAttribute("index").toIntOrNull()?.takeIf { it >= 0 } ?: childIndex
    val className = element.getAttribute("class").orEmpty()
    val resourceId = element.getAttribute("resource-id").orEmpty()
    val rawBounds = element.getAttribute("bounds").orEmpty()
    val password = element.flag("password")
    return UiHierarchyNode(
        id = id,
        parentId = parentId,
        depth = depth,
        index = displayIndex,
        className = className,
        shortClassName = shortClassName(className),
        resourceId = resourceId,
        shortResourceId = resourceId.substringAfterLast('/'),
        text = element.getAttribute("text").maskPassword(password),
        contentDesc = element.getAttribute("content-desc").maskPassword(password),
        packageName = element.getAttribute("package").orEmpty(),
        bounds = parseBounds(rawBounds) ?: UiBounds.Zero,
        rawBounds = rawBounds,
        clickable = element.flag("clickable"),
        enabled = element.flag("enabled"),
        focusable = element.flag("focusable"),
        focused = element.flag("focused"),
        selected = element.flag("selected"),
        checked = element.flag("checked"),
        checkable = element.flag("checkable"),
        scrollable = element.flag("scrollable"),
        longClickable = element.flag("long-clickable"),
        password = password,
        children = element.childElements()
            .filter { it.tagName == "node" }
            .mapIndexed { childIndex, child ->
                parseNode(
                    element = child,
                    id = "$id/$childIndex",
                    parentId = id,
                    depth = depth + 1,
                    childIndex = childIndex,
                    windowLayer = windowLayer,
                    windowTitle = windowTitle,
                    windowType = windowType
                )
            },
        windowLayer = windowLayer,
        windowTitle = windowTitle,
        windowType = windowType
    )
}

private fun Element.flag(name: String): Boolean =
    getAttribute(name).equals("true", ignoreCase = true)

// Android InputType 的低 12 位包含输入类别和变体，其他标记不参与密码判断。
private val passwordInputTypes = setOf(0x81, 0x91, 0xe1, 0x12)

internal fun isPasswordInput(inputType: String?): Boolean {
    val value = inputType ?: return false
    val type = value.toIntOrNull() ?: value.takeIf { it.startsWith("0x", ignoreCase = true) }
        ?.drop(2)?.toIntOrNull(16) ?: return false
    return (type and 0xfff) in passwordInputTypes
}

internal fun String?.maskPassword(password: Boolean): String {
    if (password && !isNullOrEmpty()) return "***"
    return orEmpty()
}

internal fun shortClassName(className: String): String {
    val simpleName = className.substringAfterLast('.')
        .substringAfterLast('$')
    return simpleName.ifEmpty { "Node" }
}

internal fun parseBounds(raw: String): UiBounds? {
    val match = BOUNDS_PATTERN.matchEntire(raw.trim()) ?: return null
    return UiBounds(
        left = match.groupValues[1].toInt(),
        top = match.groupValues[2].toInt(),
        right = match.groupValues[3].toInt(),
        bottom = match.groupValues[4].toInt()
    )
}

fun searchUiHierarchyNodes(
    tree: UiHierarchyTree,
    query: String
): UiHierarchySearchResult {
    // 搜索范围固定为 id、text、contentDesc、className 四个字段。
    if (query.isBlank()) return UiHierarchySearchResult(emptyList(), emptySet())
    val matches = tree.allNodes.filter { node ->
        node.resourceId.contains(query, ignoreCase = true) ||
            node.text.contains(query, ignoreCase = true) ||
            node.contentDesc.contains(query, ignoreCase = true) ||
            node.className.contains(query, ignoreCase = true)
    }
    val ancestors = mutableSetOf<String>()
    matches.forEach { node ->
        ancestors += ancestorPath(tree, node.id).map(UiHierarchyNode::id)
    }
    return UiHierarchySearchResult(
        matchIds = matches.map(UiHierarchyNode::id),
        ancestorIds = ancestors
    )
}

fun findDeepestNodeAt(tree: UiHierarchyTree, x: Int, y: Int): UiHierarchyNode? {
    // 命中顺序：窗口 layer、节点深度、面积、预序索引。
    // 上层窗口即使节点更浅，也优先于被覆盖的背景节点。
    var result: UiHierarchyNode? = null
    var resultOrder = -1
    tree.allNodes.forEachIndexed { order, node ->
        if (!node.windowTouchable || !node.hasValidBounds || !node.bounds.contains(x, y)) return@forEachIndexed
        val current = result
        val moreSpecific = current == null ||
            when {
                node.windowLayer != current.windowLayer -> node.windowLayer > current.windowLayer
                node.depth != current.depth -> node.depth > current.depth
                node.bounds.area != current.bounds.area -> node.bounds.area < current.bounds.area
                else -> order > resultOrder
            }
        if (moreSpecific) {
            result = node
            resultOrder = order
        }
    }
    return result
}

fun ancestorPath(tree: UiHierarchyTree, nodeId: String): List<UiHierarchyNode> {
    val node = tree.nodeById[nodeId] ?: return emptyList()
    val result = ArrayList<UiHierarchyNode>()
    var parentId = node.parentId
    while (parentId != null) {
        val parent = tree.nodeById[parentId] ?: break
        result += parent
        parentId = parent.parentId
    }
    result.reverse()
    return result
}

fun nodeRoute(tree: UiHierarchyTree, nodeId: String): String {
    // route 只连接真实 View 节点，不包含 B1 代理生成的窗口包装。
    val node = tree.nodeById[nodeId] ?: return ""
    val chain = ancestorPath(tree, nodeId) + node
    return chain.joinToString(prefix = "/", separator = "/") {
        val name = it.className.ifBlank { it.shortClassName }
        "$name[${it.index}]"
    }
}

fun flattenVisibleNodes(
    tree: UiHierarchyTree,
    expandedIds: Set<String> = emptySet(),
    roots: List<UiHierarchyNode> = tree.roots
): List<UiHierarchyNode> {
    val result = ArrayList<UiHierarchyNode>()
    val stack = ArrayDeque<UiHierarchyNode>()
    roots.asReversed().forEach(stack::addLast)
    while (stack.isNotEmpty()) {
        val node = stack.removeLast()
        result += node
        if (node.id in expandedIds) {
            node.children.asReversed().forEach(stack::addLast)
        }
    }
    return result
}
