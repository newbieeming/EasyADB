package me.newbieeming.screen.uihierarchy

data class UiBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Long get() = width.toLong() * height.toLong()

    fun contains(x: Int, y: Int): Boolean =
        x >= left && x < right && y >= top && y < bottom

    fun formatRaw(): String = "[$left,$top][$right,$bottom]"

    fun formatDisplay(): String = "${formatRaw()} ($width×$height)"

    companion object {
        val Zero = UiBounds(0, 0, 0, 0)
    }
}

/** 多窗口捕获中的窗口信息，layer 对应系统的 Z-order。 */
data class UiHierarchyWindow(
    val id: String,
    val title: String,
    val type: String,
    val layer: Int,
    val active: Boolean,
    val focused: Boolean,
    val bounds: UiBounds,
    val source: String = "UiAutomation"
)

data class UiHierarchyNode(
    val id: String,
    val parentId: String?,
    val depth: Int,
    val index: Int,
    val className: String,
    val shortClassName: String,
    val resourceId: String,
    val shortResourceId: String,
    val text: String,
    val contentDesc: String,
    val packageName: String,
    val bounds: UiBounds,
    val rawBounds: String,
    val clickable: Boolean,
    val enabled: Boolean,
    val focusable: Boolean,
    val focused: Boolean,
    val selected: Boolean,
    val checked: Boolean,
    val checkable: Boolean,
    val scrollable: Boolean,
    val longClickable: Boolean,
    val password: Boolean,
    val children: List<UiHierarchyNode>,
    /** 所在窗口的 Z-order 层级，用于点击命中的第一优先级。 */
    val windowLayer: Int = 0,
    /** 所在窗口标题，供多窗口树视图显示。 */
    val windowTitle: String = "",
    val source: String = "UiAutomation",
    val windowPid: Int? = null,
    val windowType: String = "",
    val windowTouchable: Boolean = true
) {
    val displayTitle: String get() = "$shortClassName[$index]"
    val hasValidBounds: Boolean get() = bounds.width > 0 && bounds.height > 0
}

data class UiHierarchyTree(
    val roots: List<UiHierarchyNode>,
    /** B1 多窗口捕获时按根节点顺序保存窗口信息。 */
    val windows: List<UiHierarchyWindow> = emptyList()
) {
    val root: UiHierarchyNode? get() = roots.firstOrNull()
    val allNodes: List<UiHierarchyNode> by lazy {
        val result = ArrayList<UiHierarchyNode>()
        val stack = ArrayDeque<UiHierarchyNode>()
        roots.asReversed().forEach(stack::addLast)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            result += node
            node.children.asReversed().forEach(stack::addLast)
        }
        result
    }
    val nodes: List<UiHierarchyNode> get() = allNodes
    val nodeById: Map<String, UiHierarchyNode> by lazy {
        allNodes.associateBy(UiHierarchyNode::id)
    }
}

data class UiHierarchySearchResult(
    val matchIds: List<String>,
    val ancestorIds: Set<String>
) {
    val matchedNodeIds: List<String> get() = matchIds
    val matchedIds: List<String> get() = matchIds
    val requiredAncestorIds: Set<String> get() = ancestorIds
    val expandedIds: Set<String> get() = ancestorIds
}
