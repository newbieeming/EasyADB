package me.newbieeming.screen.uihierarchy

internal val applicationWindowTypes = setOf(
    "application", "BASE_APPLICATION", "APPLICATION", "APPLICATION_STARTING", "DRAWN_APPLICATION"
)

/**
 * 将 dumpsys activity 补偿窗口合并进主树。
 * 若提供 dumpsys window 窗口列表且能匹配目标 Activity 与已有窗口，则按真实 Z-order 插入并同步 touchable；
 * 否则沿用默认规则放在应用窗口之上，并将系统窗口顺移抬高。
 */
internal fun mergeSupplementWindow(
    baseTree: UiHierarchyTree,
    supplementWindow: UiHierarchyWindow,
    supplementRoot: UiHierarchyNode,
    focusedActivity: String = "",
    windowInfos: List<WindowInfo> = emptyList()
): UiHierarchyTree {
    val basePairs = baseWindowRootPairs(baseTree)
    val targetKey = normalizeComponent(focusedActivity)
    val supplementInfo = if (targetKey != null) {
        windowInfos.firstOrNull { normalizeComponent(it.title) == targetKey }
    } else {
        null
    }
    if (supplementInfo != null) {
        val mergedByZOrder = mergeByRealZOrder(basePairs, supplementWindow, supplementRoot, supplementInfo, windowInfos)
        if (mergedByZOrder != null) return mergedByZOrder
    }

    val layers = IntArray(basePairs.size) { basePairs[it].first.layer }
    val (applications, overlays) = basePairs.indices.partition {
        basePairs[it].first.type in applicationWindowTypes
    }
    val supplementLayer = (applications.maxOfOrNull { layers[it] } ?: 0) + 1
    var previousLayer = supplementLayer
    for (index in overlays.sortedBy { layers[it] }) {
        layers[index] = maxOf(layers[index], previousLayer + 1)
        previousLayer = layers[index]
    }

    val mergedWindows = ArrayList<UiHierarchyWindow>(basePairs.size + 1)
    val mergedRoots = ArrayList<UiHierarchyNode>(basePairs.size + 1)
    basePairs.forEachIndexed { index, (window, root) ->
        val updatedWindow = window.copy(layer = layers[index])
        mergedWindows += updatedWindow
        mergedRoots += root.copyWindow(updatedWindow)
    }

    val updatedSupplementWindow = supplementWindow.copy(layer = supplementLayer)
    mergedWindows += updatedSupplementWindow
    mergedRoots += supplementRoot.copyWindow(updatedSupplementWindow)
    return UiHierarchyTree(roots = mergedRoots, windows = mergedWindows)
}

private fun mergeByRealZOrder(
    basePairs: List<Pair<UiHierarchyWindow, UiHierarchyNode>>,
    supplementWindow: UiHierarchyWindow,
    supplementRoot: UiHierarchyNode,
    supplementInfo: WindowInfo,
    windowInfos: List<WindowInfo>
): UiHierarchyTree? {
    val matchedRealLayers = basePairs.map { (window, root) ->
        matchRealWindowLayer(window, root, windowInfos)
    }
    if (matchedRealLayers.all { it == null }) return null

    // 已匹配到真实层级的窗口直接按 dumpsys window 顺序比较；未匹配窗口保持原本在应用窗口之上的相对位置。
    val entries = ArrayList<ZOrderEntry>(basePairs.size + 1)
    basePairs.forEachIndexed { index, (window, root) ->
        val realLayer = matchedRealLayers[index]
        val sortKey = realLayer ?: if (window.type in applicationWindowTypes) {
            supplementInfo.layer - 1
        } else {
            Int.MAX_VALUE - (basePairs.size - index)
        }
        entries += ZOrderEntry(
            window = window,
            root = root,
            sortLayer = sortKey,
            fallbackOrder = index,
            touchableOverride = null
        )
    }
    entries += ZOrderEntry(
        window = supplementWindow,
        root = supplementRoot,
        sortLayer = supplementInfo.layer,
        fallbackOrder = basePairs.size,
        touchableOverride = supplementInfo.touchable
    )
    entries.sortWith(compareBy<ZOrderEntry>({ it.sortLayer }, { it.fallbackOrder }))

    val mergedWindows = ArrayList<UiHierarchyWindow>(entries.size)
    val mergedRoots = ArrayList<UiHierarchyNode>(entries.size)
    entries.forEachIndexed { assignedLayer, entry ->
        val updatedWindow = entry.window.copy(layer = assignedLayer)
        mergedWindows += updatedWindow
        mergedRoots += entry.root.copyWindow(updatedWindow, entry.touchableOverride)
    }
    return UiHierarchyTree(roots = mergedRoots, windows = mergedWindows)
}

private fun matchRealWindowLayer(
    window: UiHierarchyWindow,
    root: UiHierarchyNode,
    windowInfos: List<WindowInfo>
): Int? {
    val windowKey = normalizeComponent(window.title)
    if (windowKey != null) {
        windowInfos.firstOrNull { normalizeComponent(it.title) == windowKey }?.let { return it.layer }
    }
    return windowInfos.firstOrNull { info ->
        val samePackage = info.packageName.isNotBlank() &&
            root.packageName.isNotBlank() &&
            info.packageName == root.packageName
        samePackage &&
            ((info.bounds.area > 0 && window.bounds == info.bounds) ||
                (root.hasValidBounds && root.bounds == info.bounds))
    }?.layer
}

private data class ZOrderEntry(
    val window: UiHierarchyWindow,
    val root: UiHierarchyNode,
    val sortLayer: Int,
    val fallbackOrder: Int,
    val touchableOverride: Boolean?
)

private fun baseWindowRootPairs(
    tree: UiHierarchyTree
): List<Pair<UiHierarchyWindow, UiHierarchyNode>> {
    if (tree.windows.isEmpty()) {
        return tree.roots.mapIndexed { index, root ->
            UiHierarchyWindow(
                id = "base-$index",
                title = root.packageName.ifBlank { "Base window" },
                type = "application",
                layer = 0,
                active = false,
                focused = false,
                bounds = root.bounds
            ) to root
        }
    }

    val pairs = ArrayList<Pair<UiHierarchyWindow, UiHierarchyNode>>(tree.windows.size)
    val pairedCount = minOf(tree.windows.size, tree.roots.size)
    for (index in 0 until pairedCount) {
        pairs += tree.windows[index] to tree.roots[index]
    }
    return pairs
}

private fun UiHierarchyNode.copyWindow(
    window: UiHierarchyWindow,
    touchableOverride: Boolean? = null
): UiHierarchyNode =
    copy(
        windowLayer = window.layer,
        windowTitle = window.title,
        windowTouchable = touchableOverride ?: windowTouchable,
        children = children.map { it.copyWindow(window, touchableOverride) }
    )
