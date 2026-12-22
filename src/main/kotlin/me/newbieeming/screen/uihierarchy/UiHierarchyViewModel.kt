package me.newbieeming.screen.uihierarchy

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.Log
import me.newbieeming.ddmlib.UiHierarchyCapture
import java.awt.image.BufferedImage
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal data class UiHierarchyUiState(
    val device: IDevice? = null,
    val screenshot: ImageBitmap? = null,
    val screenshotWidth: Int = 0,
    val screenshotHeight: Int = 0,
    val tree: UiHierarchyTree? = null,
    val activity: String = "",
    val capturedAt: String = "",
    val capturing: Boolean = false,
    val enhanced: Boolean = false,
    val error: String? = null,
    val selectedNodeId: String? = null,
    val expandedNodeIds: Set<String> = emptySet(),
    val expandedWindowIds: Set<String> = emptySet(),
    val searchQuery: String = "",
    val matchIds: List<String> = emptyList(),
    val currentMatchIndex: Int = -1,
    val scrollToNodeId: String? = null
) {
    val selectedNode: UiHierarchyNode?
        get() = selectedNodeId?.let { tree?.nodeById?.get(it) }
}

private val CAPTURE_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss")
private const val CAPTURE_TIMEOUT_MS = 30_000L

internal class UiHierarchyViewModel : BaseViewModel<UiHierarchyUiState>() {
    private var captureJob: Job? = null
    override val _uiState = MutableStateFlow(UiHierarchyUiState(device = DeviceManager.device.value))

    init {
        viewModelScope.launch {
            DeviceManager.device.collectLatest { device ->
                // 设备切换时终止旧任务并清空窗口、搜索与选择状态，避免显示旧设备数据。
                captureJob?.cancel()
                captureJob = null
                _uiState.value = UiHierarchyUiState(device = device)
            }
        }
    }

    fun setEnhanced(enabled: Boolean) {
        _uiState.update { it.copy(enhanced = enabled) }
    }

    fun expandAll() {
        // 全部展开同时恢复窗口分组与所有含子节点的条目。
        val tree = _uiState.value.tree ?: return
        _uiState.update {
            it.copy(
                expandedNodeIds = tree.allNodes
                    .filter { node -> node.children.isNotEmpty() }
                    .mapTo(mutableSetOf(), UiHierarchyNode::id),
                expandedWindowIds = tree.windows.mapTo(mutableSetOf(), UiHierarchyWindow::id)
            )
        }
    }

    fun collapseAll() {
        _uiState.update {
            it.copy(
                expandedNodeIds = emptySet(),
                expandedWindowIds = emptySet()
            )
        }
    }

    fun capture() {
        val current = _uiState.value
        if (current.capturing) return
        val device = current.device ?: return
        captureJob?.cancel()
        captureJob = viewModelScope.launch {
            _uiState.update { it.copy(capturing = true, error = null) }
            val request = coroutineContext.job
            var stage = "screenshot"
            // 在主线程独立结束等待，并校验设备与请求归属，防止旧超时污染新状态。
            val timeout = launch {
                delay(CAPTURE_TIMEOUT_MS)
                if (!isActive || !isCurrentDevice(device) || captureJob !== request) return@launch
                Log.w("UiHierarchy", "Capture timed out at $stage, enhanced=${current.enhanced}")
                _uiState.update { it.copy(capturing = false, error = getString("uihierarchy.error.timeout")) }
                request.cancel()
            }
            try {
                // 截图、层级与 Activity 都按当前设备校验，设备切换后丢弃旧结果。
                val image = runInterruptible(Dispatchers.IO) {
                    DeviceOperate.screenshot(device)
                        ?: throw IOException(getString("uihierarchy.error.screenshot"))
                }
                ensureActive()
                if (!isCurrentDevice(device) || captureJob !== request) return@launch
                stage = "focusedActivity"
                val focusedActivity = DeviceOperate.findFocusedAppActivity(device)
                    .ifBlank { DeviceOperate.findCurrentActivity(device) }
                ensureActive()
                if (!isCurrentDevice(device) || captureJob !== request) return@launch
                stage = "hierarchy"
                val tree = withContext(Dispatchers.Default) {
                    captureWithFocusCompensation(device, focusedActivity, current.enhanced)
                }
                ensureActive()
                if (!isCurrentDevice(device) || captureJob !== request) return@launch
                stage = "bitmap"
                val bitmap = withContext(Dispatchers.Default) {
                    (image as BufferedImage).toComposeImageBitmap()
                }
                ensureActive()
                if (!isCurrentDevice(device) || captureJob !== request) return@launch
                val expanded = initialExpandedNodeIds(tree)
                _uiState.update {
                    it.copy(
                        screenshot = bitmap,
                        screenshotWidth = bitmap.width,
                        screenshotHeight = bitmap.height,
                        tree = tree,
                        activity = focusedActivity,
                        capturedAt = LocalTime.now().format(CAPTURE_TIME_FORMATTER),
                        capturing = false,
                        error = null,
                        selectedNodeId = null,
                        expandedNodeIds = expanded,
                        expandedWindowIds = tree.windows.mapTo(mutableSetOf(), UiHierarchyWindow::id),
                        searchQuery = "",
                        matchIds = emptyList(),
                        currentMatchIndex = -1,
                        scrollToNodeId = null
                    )
                }
            } catch (exception: Exception) {
                ensureActive()
                if (!isCurrentDevice(device) || captureJob !== request) return@launch
                Log.e("UiHierarchy", "Capture failed at $stage, enhanced=${current.enhanced}", exception)
                _uiState.update {
                    it.copy(
                        capturing = false,
                        error = exception.message?.takeIf(String::isNotBlank)
                            ?: getString("uihierarchy.error.captureFailed")
                    )
                }
            } finally {
                timeout.cancel()
                if (captureJob === request && _uiState.value.capturing) {
                    _uiState.update { it.copy(capturing = false) }
                }
            }
        }
    }

    fun selectNode(nodeId: String, scrollIntoView: Boolean = false) {
        val tree = _uiState.value.tree ?: return
        if (tree.nodeById[nodeId] == null) return
        val ancestors = ancestorPath(tree, nodeId).mapTo(mutableSetOf(), UiHierarchyNode::id)
        // 选择窗口内节点时同步展开对应窗口标题，搜索跳转同样使用该规则。
        val windowIds = windowIdsForNode(tree, tree.nodeById.getValue(nodeId))
        _uiState.update {
            it.copy(
                selectedNodeId = nodeId,
                expandedNodeIds = it.expandedNodeIds + ancestors,
                expandedWindowIds = it.expandedWindowIds + windowIds,
                scrollToNodeId = if (scrollIntoView) nodeId else it.scrollToNodeId
            )
        }
    }

    fun hitTestScreenshot(x: Int, y: Int): Boolean {
        val tree = _uiState.value.tree ?: return false
        val node = findDeepestNodeAt(tree, x, y) ?: return false
        selectNode(node.id, scrollIntoView = true)
        return true
    }

    fun toggleExpand(nodeId: String) {
        val node = _uiState.value.tree?.nodeById?.get(nodeId) ?: return
        if (node.children.isEmpty()) return
        _uiState.update {
            it.copy(
                expandedNodeIds = if (nodeId in it.expandedNodeIds) {
                    it.expandedNodeIds - nodeId
                } else {
                    it.expandedNodeIds + nodeId
                }
            )
        }
    }

    fun toggleWindowExpand(windowId: String) {
        if (_uiState.value.tree?.windows?.any { it.id == windowId } != true) return
        _uiState.update {
            it.copy(
                expandedWindowIds = if (windowId in it.expandedWindowIds) {
                    it.expandedWindowIds - windowId
                } else {
                    it.expandedWindowIds + windowId
                }
            )
        }
    }

    fun updateSearchQuery(query: String) {
        val tree = _uiState.value.tree
        val result = if (tree == null) {
            UiHierarchySearchResult(emptyList(), emptySet())
        } else {
            searchUiHierarchyNodes(tree, query)
        }
        val firstMatch = result.matchIds.firstOrNull()
        val expandedWindows = tree?.let { currentTree ->
            result.matchIds
                .mapNotNull(currentTree.nodeById::get)
                .flatMap { windowIdsForNode(currentTree, it) }
                .toSet()
        }.orEmpty()
        _uiState.update {
            it.copy(
                searchQuery = query,
                matchIds = result.matchIds,
                currentMatchIndex = if (result.matchIds.isEmpty()) -1 else 0,
                selectedNodeId = firstMatch ?: it.selectedNodeId,
                expandedNodeIds = it.expandedNodeIds + result.ancestorIds,
                expandedWindowIds = it.expandedWindowIds + expandedWindows,
                scrollToNodeId = firstMatch
            )
        }
    }

    fun jumpMatch(direction: Int) {
        val state = _uiState.value
        val count = state.matchIds.size
        if (count == 0) return
        val currentIndex = if (state.currentMatchIndex in state.matchIds.indices) {
            state.currentMatchIndex
        } else if (direction >= 0) {
            -1
        } else {
            0
        }
        val nextIndex = Math.floorMod(currentIndex + if (direction >= 0) 1 else -1, count)
        val nodeId = state.matchIds[nextIndex]
        val ancestors = state.tree
            ?.let { ancestorPath(it, nodeId) }
            .orEmpty()
            .mapTo(mutableSetOf(), UiHierarchyNode::id)
        val expandedWindows = state.tree?.let { tree ->
            tree.nodeById[nodeId]?.let { windowIdsForNode(tree, it) }
        }.orEmpty()
        _uiState.update {
            it.copy(
                currentMatchIndex = nextIndex,
                selectedNodeId = nodeId,
                expandedNodeIds = it.expandedNodeIds + ancestors,
                expandedWindowIds = it.expandedWindowIds + expandedWindows,
                scrollToNodeId = nodeId
            )
        }
    }

    fun clearSearch() {
        updateSearchQuery("")
    }

    fun consumeScrollRequest(nodeId: String) {
        if (_uiState.value.scrollToNodeId == nodeId) {
            _uiState.update { it.copy(scrollToNodeId = null) }
        }
    }

    fun copyField(value: String) {
        ClipboardUtil.setSysClipboardText(value)
    }

    private suspend fun captureWithFocusCompensation(
        device: IDevice,
        focusedActivity: String,
        enhanced: Boolean
    ): UiHierarchyTree {
        var primaryError: Exception? = null
        val primaryTree = try {
            parseUiHierarchyXml(UiHierarchyCapture.capture(device))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            primaryError = exception
            null
        }
        if (enhanced) {
            val tree = captureEnhancedWindows(device, primaryTree, focusedActivity)
            if (tree != null) return compensateFocusedActivity(tree, focusedActivity, device)
        }
        if (primaryTree == null) {
            return try {
                captureActivityFallback(device, focusedActivity)
            } catch (exception: CancellationException) {
                throw exception
            } catch (fallbackError: Exception) {
                throw primaryError ?: fallbackError
            }
        }
        return compensateFocusedActivity(primaryTree, focusedActivity, device)
    }

    private suspend fun compensateFocusedActivity(
        tree: UiHierarchyTree,
        focusedActivity: String,
        device: IDevice
    ): UiHierarchyTree {
        if (focusedActivity.isBlank() || tree.containsActivity(focusedActivity)) return tree
        val supplement = loadActivitySupplement(device, focusedActivity) ?: return tree
        // 仅在需要补窗时读取真实 Z-order，避免底层桌面覆盖上层嵌入窗口。
        val windowDump = DeviceOperate.queryShell("dumpsys window windows", device)
        val windows = if (windowDump.isNotBlank()) windowInfo(windowDump) else emptyList()
        return mergeSupplementWindow(
            baseTree = tree,
            supplementWindow = supplement.window,
            supplementRoot = supplement.root,
            focusedActivity = focusedActivity,
            windowInfos = windows
        )
    }

    private suspend fun loadActivitySupplement(
        device: IDevice,
        focusedActivity: String
    ): ActivityViewHierarchy? {
        return try {
            val dump = DeviceOperate.dumpActivityViewHierarchy(focusedActivity, device)
            parseActivityViewHierarchy(dump, focusedActivity)
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun captureActivityFallback(
        device: IDevice,
        focusedActivity: String
    ): UiHierarchyTree {
        val component = focusedActivity.takeIf(String::isNotBlank)
        val dump = DeviceOperate.dumpActivityViewHierarchy(component, device)
        val supplement = parseActivityViewHierarchy(dump, component)
            ?: throw IOException("dumpsys activity did not return a parseable View Hierarchy")
        return UiHierarchyTree(
            roots = listOf(supplement.root),
            windows = listOf(supplement.window)
        )
    }

    private fun initialExpandedNodeIds(tree: UiHierarchyTree): Set<String> {
        val maxAutoDepth = if (tree.allNodes.size <= 120) Int.MAX_VALUE else 4
        return tree.allNodes
            .filter { it.children.isNotEmpty() && it.depth < maxAutoDepth }
            .mapTo(mutableSetOf(), UiHierarchyNode::id)
    }

    private fun windowIdsForNode(tree: UiHierarchyTree, node: UiHierarchyNode): List<String> =
        if (tree.windows.size <= 1) {
            emptyList()
        } else {
            // 多窗口节点通过 layer 与标题映射回窗口状态。
            tree.windows
                .filter {
                    it.layer == node.windowLayer &&
                        (node.windowTitle.isBlank() || it.title == node.windowTitle)
                }
                .map(UiHierarchyWindow::id)
        }

    private fun isCurrentDevice(device: IDevice): Boolean =
        DeviceManager.device.value === device && _uiState.value.device === device

    override fun onCleared() {
        captureJob?.cancel()
        super.onCleared()
    }
}
