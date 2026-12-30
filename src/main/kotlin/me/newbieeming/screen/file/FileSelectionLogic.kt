package me.newbieeming.screen.file

import me.newbieeming.ddmlib.DeviceFileEntry

/** 图标视图最小缩放比例 */
const val GRID_ZOOM_MIN = 0.70f

/** 图标视图最大缩放比例 */
const val GRID_ZOOM_MAX = 1.80f

/** 图标视图默认缩放比例 */
const val GRID_ZOOM_DEFAULT = 1.0f

/** 图标视图渐进显示文件大小元信息的缩放阈值 */
const val GRID_ZOOM_META_REVEAL = 1.35f

private const val GRID_WHEEL_ZOOM_STEP = 0.08f
private const val GRID_WHEEL_MAX_DELTA = 4.0f

/** 文件浏览器视图模式 */
enum class FileViewMode {
    List,
    Grid;

    companion object {
        /**
         * 将偏好配置字符串安全解析为视图模式
         *
         * @param raw 持久化存储中的原始值
         * @return 匹配的视图模式，无效值回退为 List
         */
        fun fromPreference(raw: String?): FileViewMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: List
    }
}

/**
 * 文件选择与键盘焦点快照
 *
 * @param selectedPaths 当前已选中的条目绝对路径集合
 * @param anchorPath 范围选择锚点路径
 * @param focusedPath 当前键盘焦点所在路径
 * @param isSelectionMode 是否处于显式多选模式
 */
data class FileSelectionSnapshot(
    val selectedPaths: Set<String> = emptySet(),
    val anchorPath: String? = null,
    val focusedPath: String? = null,
    val isSelectionMode: Boolean = false
)

/**
 * 已选条目的文件与文件夹数量统计
 *
 * @param fileCount 非目录文件数量
 * @param folderCount 目录数量
 */
data class FileSelectionCounts(
    val fileCount: Int,
    val folderCount: Int
) {
    val totalCount: Int
        get() = fileCount + folderCount
}

/**
 * 将图标视图缩放比例限制在合法区间内，非有限数值回退为默认值
 *
 * @param scale 待规整的缩放比例
 * @return 落在合法区间内的缩放比例
 */
fun clampGridZoom(scale: Float): Float =
    if (scale.isFinite()) scale.coerceIn(GRID_ZOOM_MIN, GRID_ZOOM_MAX) else GRID_ZOOM_DEFAULT

/**
 * 根据滚轮纵向增量计算图标视图的新缩放比例，向上滚轮（负值）放大、向下滚轮（正值）缩小
 *
 * @param current 当前缩放比例
 * @param deltaY 滚轮纵向偏移量
 * @return 规整后的目标缩放比例
 */
fun applyGridWheelZoom(current: Float, deltaY: Float): Float {
    val base = clampGridZoom(current)
    if (!deltaY.isFinite() || deltaY == 0f) return base
    val clampedDelta = deltaY.coerceIn(-GRID_WHEEL_MAX_DELTA, GRID_WHEEL_MAX_DELTA)
    return clampGridZoom(base - clampedDelta * GRID_WHEEL_ZOOM_STEP)
}

/** 文件选择、范围选择、焦点移动与可见项对账纯逻辑 */
object FileSelectionLogic {

    /** 返回清空后的选择快照 */
    fun clearSelection(): FileSelectionSnapshot = FileSelectionSnapshot()

    /**
     * 单击选中单个条目，清空其他已选项并更新锚点与焦点
     *
     * @param path 被选中的条目路径
     * @return 更新后的选择快照
     */
    fun selectSingle(path: String): FileSelectionSnapshot = FileSelectionSnapshot(
        selectedPaths = setOf(path),
        anchorPath = path,
        focusedPath = path,
        isSelectionMode = false
    )

    /**
     * 切换单个条目的勾选状态，不影响其他已选项，同时更新锚点与焦点
     *
     * @param current 当前选择快照
     * @param path 待切换勾选状态的条目路径
     * @param preserveEmptySelectionMode 取消最后一项后是否保留显式多选模式
     * @return 更新后的选择快照
     */
    fun toggleSelection(
        current: FileSelectionSnapshot,
        path: String,
        preserveEmptySelectionMode: Boolean = false
    ): FileSelectionSnapshot {
        val nextSelected = if (path in current.selectedPaths) {
            current.selectedPaths - path
        } else {
            current.selectedPaths + path
        }
        val nextSelectionMode = when {
            nextSelected.isNotEmpty() -> true
            preserveEmptySelectionMode -> current.isSelectionMode
            else -> false
        }
        return FileSelectionSnapshot(
            selectedPaths = nextSelected,
            anchorPath = path,
            focusedPath = path,
            isSelectionMode = nextSelectionMode
        )
    }

    /**
     * 按当前可见排序列表执行连续范围选择，并保持锚点不变以支持连续扩展
     *
     * @param current 当前选择快照
     * @param targetPath 本次范围选择的终点路径
     * @param visiblePaths 当前界面可见顺序的路径列表
     * @param additive 是否与既有已选项合并（对应 Shift+Cmd/Ctrl）
     * @return 更新后的选择快照
     */
    fun selectRange(
        current: FileSelectionSnapshot,
        targetPath: String,
        visiblePaths: List<String>,
        additive: Boolean = false
    ): FileSelectionSnapshot {
        val targetIndex = visiblePaths.indexOf(targetPath)
        if (targetIndex < 0) return current
        val anchorPath = resolveRangeAnchor(current, targetPath, visiblePaths)
        val anchorIndex = visiblePaths.indexOf(anchorPath)
        val start = minOf(anchorIndex, targetIndex)
        val end = maxOf(anchorIndex, targetIndex)
        val rangePaths = visiblePaths.subList(start, end + 1)
        val nextSelected = if (additive) current.selectedPaths + rangePaths else rangePaths.toSet()
        return FileSelectionSnapshot(
            selectedPaths = nextSelected,
            anchorPath = anchorPath,
            focusedPath = targetPath,
            isSelectionMode = current.isSelectionMode || nextSelected.size > 1
        )
    }

    /**
     * 按偏移量计算键盘导航的目标路径，安全限制在可见列表范围内
     *
     * @param current 当前选择快照
     * @param visiblePaths 当前界面可见顺序的路径列表
     * @param delta 索引偏移量（如 -1/+1 或 -columns/+columns）
     * @return 目标路径，列表为空时返回 null
     */
    fun resolveMovedFocusPath(
        current: FileSelectionSnapshot,
        visiblePaths: List<String>,
        delta: Int
    ): String? {
        if (visiblePaths.isEmpty()) return null
        val currentIndex = resolveCurrentIndex(current, visiblePaths)
        val nextIndex = if (currentIndex < 0) {
            if (delta < 0) visiblePaths.lastIndex else 0
        } else {
            (currentIndex + delta).coerceIn(0, visiblePaths.lastIndex)
        }
        return visiblePaths[nextIndex]
    }

    /**
     * 按方向键偏移量移动焦点并根据修饰键决定单选、范围扩展或仅移焦点
     *
     * @param current 当前选择快照
     * @param visiblePaths 当前界面可见顺序的路径列表
     * @param delta 索引偏移量
     * @param extendRange 是否扩展连续范围选择（Shift+方向键）
     * @param focusOnly 是否仅移动焦点而保持已选项不变（Cmd/Ctrl+方向键）
     * @param additive 范围扩展时是否保留既有已选项并追加新区间（Shift+Cmd/Ctrl+方向键）
     * @return 更新后的选择快照
     */
    fun moveFocus(
        current: FileSelectionSnapshot,
        visiblePaths: List<String>,
        delta: Int,
        extendRange: Boolean = false,
        focusOnly: Boolean = false,
        additive: Boolean = false
    ): FileSelectionSnapshot {
        val targetPath = resolveMovedFocusPath(current, visiblePaths, delta) ?: return current
        return moveFocusToTarget(current, targetPath, visiblePaths, extendRange, focusOnly, additive)
    }

    /**
     * 将焦点移动到指定目标路径并根据模式更新选择状态
     *
     * @param current 当前选择快照
     * @param targetPath 目标条目路径
     * @param visiblePaths 当前界面可见顺序的路径列表
     * @param extendRange 是否扩展连续范围选择
     * @param focusOnly 是否仅移动焦点而保持已选项不变
     * @param additive 范围扩展时是否保留既有已选项并追加新区间
     * @return 更新后的选择快照
     */
    fun moveFocusToTarget(
        current: FileSelectionSnapshot,
        targetPath: String,
        visiblePaths: List<String>,
        extendRange: Boolean = false,
        focusOnly: Boolean = false,
        additive: Boolean = false
    ): FileSelectionSnapshot {
        if (targetPath !in visiblePaths) return current
        return when {
            extendRange -> selectRange(current, targetPath, visiblePaths, additive = additive)
            focusOnly -> current.copy(focusedPath = targetPath)
            else -> selectSingle(targetPath)
        }
    }

    /**
     * 在筛选或目录刷新后，将已选项、锚点与焦点与当前可见列表对账
     *
     * @param current 当前选择快照
     * @param visiblePaths 筛选或刷新后仍可见的路径列表
     * @param preserveEmptySelectionMode 可见已选项为空时是否保留显式多选模式
     * @return 对账后的选择快照
     */
    fun reconcileVisible(
        current: FileSelectionSnapshot,
        visiblePaths: List<String>,
        preserveEmptySelectionMode: Boolean = false
    ): FileSelectionSnapshot {
        val visibleSet = visiblePaths.toSet()
        val remainingSelected = current.selectedPaths.intersect(visibleSet)
        val fallbackPath = visiblePaths.firstOrNull { it in remainingSelected }
        val nextAnchor = current.anchorPath?.takeIf { it in visibleSet } ?: fallbackPath
        val nextFocus = current.focusedPath?.takeIf { it in visibleSet } ?: nextAnchor
        val nextSelectionMode = when {
            remainingSelected.isNotEmpty() -> current.isSelectionMode
            preserveEmptySelectionMode -> current.isSelectionMode
            else -> false
        }
        return FileSelectionSnapshot(
            selectedPaths = remainingSelected,
            anchorPath = nextAnchor,
            focusedPath = nextFocus,
            isSelectionMode = nextSelectionMode
        )
    }

    /**
     * 统计已选路径集合中的文件与文件夹数量
     *
     * @param entries 当前目录条目列表
     * @param selectedPaths 已选路径集合
     * @return 文件与文件夹数量统计
     */
    fun summarizeSelection(
        entries: List<DeviceFileEntry>,
        selectedPaths: Set<String>
    ): FileSelectionCounts {
        if (selectedPaths.isEmpty() || entries.isEmpty()) {
            return FileSelectionCounts(fileCount = 0, folderCount = 0)
        }
        return summarizeEntries(entries.filter { it.absolutePath in selectedPaths })
    }

    /**
     * 统计给定条目列表中的文件与文件夹数量
     *
     * @param entries 待统计的目录条目列表
     * @return 文件与文件夹数量统计
     */
    fun summarizeEntries(entries: List<DeviceFileEntry>): FileSelectionCounts {
        var files = 0
        var folders = 0
        for (entry in entries) {
            if (entry.isDirectory) folders++ else files++
        }
        return FileSelectionCounts(fileCount = files, folderCount = folders)
    }

    private fun resolveRangeAnchor(
        current: FileSelectionSnapshot,
        targetPath: String,
        visiblePaths: List<String>
    ): String {
        val anchor = current.anchorPath
        if (anchor != null && anchor in visiblePaths) return anchor
        val focused = current.focusedPath
        if (focused != null && focused in visiblePaths) return focused
        val singleSelected = current.selectedPaths.singleOrNull()
        if (singleSelected != null && singleSelected in visiblePaths) return singleSelected
        return targetPath
    }

    private fun resolveCurrentIndex(
        current: FileSelectionSnapshot,
        visiblePaths: List<String>
    ): Int {
        val focusedIndex = current.focusedPath?.let(visiblePaths::indexOf) ?: -1
        if (focusedIndex >= 0) return focusedIndex
        val anchorIndex = current.anchorPath?.let(visiblePaths::indexOf) ?: -1
        if (anchorIndex >= 0) return anchorIndex
        val singleSelected = current.selectedPaths.singleOrNull() ?: return -1
        return visiblePaths.indexOf(singleSelected)
    }
}
