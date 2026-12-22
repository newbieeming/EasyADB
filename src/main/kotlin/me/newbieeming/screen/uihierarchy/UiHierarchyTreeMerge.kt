package me.newbieeming.screen.uihierarchy

private val applicationWindowTypes = setOf(
    "application", "BASE_APPLICATION", "APPLICATION", "APPLICATION_STARTING", "DRAWN_APPLICATION"
)

/**
 * 将 dumpsys activity 补偿窗口合并进主树。
 * 补偿窗口位于应用窗口之上，系统窗口按照原有顺序向上移动，直到层级不再冲突。
 */
internal fun mergeSupplementWindow(
    baseTree: UiHierarchyTree,
    supplementWindow: UiHierarchyWindow,
    supplementRoot: UiHierarchyNode
): UiHierarchyTree {
    val basePairs = baseWindowRootPairs(baseTree)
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

private fun UiHierarchyNode.copyWindow(window: UiHierarchyWindow): UiHierarchyNode =
    copy(
        windowLayer = window.layer,
        windowTitle = window.title,
        children = children.map { it.copyWindow(window) }
    )
