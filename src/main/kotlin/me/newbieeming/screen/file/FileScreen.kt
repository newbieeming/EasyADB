package me.newbieeming.screen.file

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Card
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.FloatingActionButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.FILE_SPLIT
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.theme.CardShape
import java.awt.datatransfer.DataFlavor

@Composable
fun FileScreen(viewModel: FileViewModel = viewModel()) {
    val device = DeviceManager.device.collectAsState().value
    val uiState = viewModel.uiState.collectAsState().value

    LaunchedEffect(viewModel) {
        viewModel.onPageOpened()
    }

    if (device == null || uiState.device !== device) {
        EmptyScreen()
    } else {
        key(device) {
            FileScreenContent(viewModel, uiState)
        }
    }
}

@Composable
private fun FileScreenContent(viewModel: FileViewModel, uiState: FileUiState) {
    val lazyListState = rememberLazyListState()

    val requester = FocusRequester()

    val coroutineScope = rememberCoroutineScope()

    SideEffect {
        requester.requestFocus()
    }

    // 监听parentPath变化，自动滚动到顶部
    LaunchedEffect(uiState.parentPath) {
        lazyListState.scrollToItem(0)
    }

    // 监听滚动状态，判断是否显示回到顶部按钮
    val showScrollToTopButton by remember {
        derivedStateOf {
            lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 0
        }
    }

    // 监听滚动状态，判断是否滑动到底部
    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = lazyListState.layoutInfo
            val totalItemsCount = layoutInfo.totalItemsCount
            val lastVisibleItemIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            totalItemsCount > 0 && lastVisibleItemIndex >= totalItemsCount - 1
        }
    }

    FileScreenSideEffects(viewModel, uiState)
    Box(
        modifier = Modifier.fillMaxSize()
            .dragAndDropTarget(
                shouldStartDragAndDrop = ::shouldStartDragAndDrop,
                target = rememberDragAndDropTarget(viewModel, uiState)
            )
            .onKeyEvent { setKeyEvent(viewModel, uiState, it) }
            .focusRequester(requester).focusable()
    ) {
        FileList(
            viewModel = viewModel, uiState = uiState, lazyListState = lazyListState
        )

        DragOverlay(uiState)

        // 回到顶部浮动按钮
        AnimatedVisibility(
            visible = showScrollToTopButton,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = tween(300, easing = EaseOutCubic)
            ) + fadeIn(animationSpec = tween(300)),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(300, easing = EaseInCubic)
            ) + fadeOut(animationSpec = tween(300)),
            modifier = Modifier.align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = if (isAtBottom) 56.dp else 16.dp)
        ) {
            FloatingActionButton(
                onClick = {
                    // 平滑滚动到顶部
                    coroutineScope.launch {
                        lazyListState.animateScrollToItem(0)
                    }
                },
                backgroundColor = MaterialTheme.colors.background,
                contentColor = MaterialTheme.colors.onBackground,
                modifier = Modifier.size(56.dp),
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 0.dp,  // 默认状态无阴影
                    pressedElevation = 2.dp   // 按压时轻微阴影
                )
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "back to top",
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // 底部过滤UI
        FilterBottomBar(
            viewModel,
            filterStr = uiState.filterStr,
            onClearFilter = { viewModel.onEvent(FileUiEvent.UI.UpdateFilter("")) },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun FileScreenSideEffects(viewModel: FileViewModel, uiState: FileUiState) {
    val snackbarHostState = LocalSnackbarHostState.current

    LaunchedEffect(uiState.toast) {
        if (uiState.toast.isNotEmpty()) {
            snackbarHostState.showSnackbar(uiState.toast, viewModel.getString("button.confirm"))
            viewModel.onEvent(FileUiEvent.UI.Toast(""))
        }
    }
}

@Composable
private fun rememberDragAndDropTarget(viewModel: FileViewModel, uiState: FileUiState): DragAndDropTarget {
    val currentDirectory by rememberUpdatedState(uiState)
    return remember(viewModel) {
        object : DragAndDropTarget {
            private var sourceDirectory: FileUiState? = null

            override fun onStarted(event: DragAndDropEvent) {
                sourceDirectory = currentDirectory
                viewModel.onEvent(FileUiEvent.Drag.StartDrag)
            }

            override fun onEnded(event: DragAndDropEvent) {
                sourceDirectory = null
                viewModel.onEvent(FileUiEvent.Drag.DragEnd)
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val directory = sourceDirectory ?: return false
                val files = extractFilesFromEvent(event)
                if (files.isNotEmpty()) {
                    viewModel.onFileOperation(FileUiEvent.FileOperation.UploadFiles(files), directory)
                    return true
                }
                return false
            }
        }
    }
}

/**
 * 处理键盘事件的优化版本
 * @param viewModel 文件视图模型
 * @param uiState 当前UI状态
 * @param event 键盘事件
 * @return 是否消费了该事件
 */
private fun setKeyEvent(viewModel: FileViewModel, uiState: FileUiState, event: KeyEvent): Boolean {
    // 只处理按键按下事件，忽略其他类型
    if (event.type != KeyEventType.KeyDown) {
        return false
    }

    val isModifierPressed = event.isCtrlPressed || event.isMetaPressed
    val keyCode = event.key.keyCode

    // 处理带修饰键的快捷键
    if (isModifierPressed) {
        return when (keyCode) {
            Key.A.keyCode -> {
                viewModel.onEvent(FileUiEvent.UI.SelectAllFiles)
                true
            }

            Key.C.keyCode -> {
                ClipboardUtil.setSysClipboardText(uiState.parentPath)
                viewModel.onEvent(FileUiEvent.UI.Toast(viewModel.getString("file.copyPath.success")))
                true
            }

            Key.V.keyCode -> {
                // 粘贴路径跳转功能
                viewModel.onEvent(FileUiEvent.Navigation.JumpToClipboardPath)
                true
            }

            Key.R.keyCode -> {
                // Ctrl+R 刷新
                viewModel.onEvent(FileUiEvent.Navigation.Refresh)
                true
            }

            else -> true // 消费其他修饰键组合，防止传递到其他组件
        }
    }

    // 处理功能键
    return when (keyCode) {
        Key.F5.keyCode -> {
            viewModel.onEvent(FileUiEvent.Navigation.Refresh)
            true
        }

        Key.Escape.keyCode -> {
            handleEscapeKey(viewModel, uiState)
            true
        }

        Key.Backspace.keyCode -> {
            handleBackspaceKey(viewModel, uiState)
            true
        }

        in Key.A.keyCode..Key.Z.keyCode -> {
            // 字母键用于过滤
            val char = Char(event.key.nativeKeyCode).lowercase()
            viewModel.onEvent(FileUiEvent.UI.UpdateFilter(uiState.filterStr + char))
            true
        }

        in Key.Zero.keyCode..Key.Nine.keyCode -> {
            // 数字键也可用于过滤
            val char = Char(event.key.nativeKeyCode)
            viewModel.onEvent(FileUiEvent.UI.UpdateFilter(uiState.filterStr + char))
            true
        }

        else -> false
    }
}

/**
 * 处理Escape键逻辑
 */
private fun handleEscapeKey(viewModel: FileViewModel, uiState: FileUiState) {
    if (uiState.isSelectionMode) {
        viewModel.onEvent(FileUiEvent.UI.ToggleSelectionMode)
    } else if (uiState.filterStr.isNotBlank()) {
        // 如果有过滤条件，先清除过滤
        viewModel.onEvent(FileUiEvent.UI.UpdateFilter(""))
    } else {
        // 否则返回上级目录
        viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath(getParentPath(uiState.parentPath)))
    }
}

/**
 * 处理Backspace键逻辑
 */
private fun handleBackspaceKey(viewModel: FileViewModel, uiState: FileUiState) {
    if (uiState.filterStr.isNotBlank()) {
        // 如果有过滤条件，删除最后一个字符
        viewModel.onEvent(FileUiEvent.UI.UpdateFilter(uiState.filterStr.dropLast(1)))
    } else {
        // 否则返回上级目录
        viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath(getParentPath(uiState.parentPath)))
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun shouldStartDragAndDrop(event: DragAndDropEvent): Boolean {
    return try {
        val transferable = event.awtTransferable
        transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) || transferable.isDataFlavorSupported(
            DataFlavor.stringFlavor
        )
    } catch (_: Exception) {
        false
    }
}


@Composable
private fun FileList(
    viewModel: FileViewModel, uiState: FileUiState, lazyListState: LazyListState
) {
    val favoritePaths = remember(uiState.favorites) { uiState.favorites.toSet() }

    LazyColumn(
        state = lazyListState,
        modifier = Modifier.fillMaxSize().padding(bottom = 6.dp)
    ) {
        stickyHeader {
            key(uiState.parentPath) { FileHeader(viewModel, uiState) }
            Spacer(modifier = Modifier.height(6.dp))
        }

        if (uiState.children.isEmpty()) {
            item {
                Box(
                    modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center
                ) {
                    FileEmptyScreen(viewModel)
                }
            }
        } else {
            items(uiState.children, key = { it.absolutePath }) { file ->
                FileContent(
                    file = file,
                    viewModel = viewModel,
                    isSelectionMode = uiState.isSelectionMode,
                    isSelected = file.absolutePath in uiState.selectedFilePaths,
                    isFavorite = file.absolutePath in favoritePaths,
                    onFileOperation = { event -> viewModel.onFileOperation(event, uiState) }
                )
            }
        }
    }

}

@Composable
private fun FilterBottomBar(
    viewModel: FileViewModel,
    filterStr: String,
    onClearFilter: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = filterStr.isNotBlank(),
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = tween(300, easing = EaseOutCubic)
        ) + fadeIn(animationSpec = tween(300)),
        exit = slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(300, easing = EaseInCubic)
        ) + fadeOut(animationSpec = tween(300)),
        modifier = modifier
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            elevation = 4.dp,
            shape = MaterialTheme.shapes.medium,
            backgroundColor = MaterialTheme.colors.surface
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Filter",
                    tint = MaterialTheme.colors.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = viewModel.getString("file.filter.label").format(filterStr),
                    style = MaterialTheme.typography.body2,
                    color = MaterialTheme.colors.onSurface,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                // 清除按钮
                IconButton(
                    onClick = onClearFilter,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear Filter",
                        tint = MaterialTheme.colors.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DragOverlay(uiState: FileUiState) {
    if (uiState.isDragging) {
        Box(
            modifier = Modifier.fillMaxSize()
                .background(MaterialTheme.colors.primary.copy(alpha = 0.1f)).padding(3.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxSize().border(
                    width = 2.dp, color = MaterialTheme.colors.primary, shape = CardShape
                ), contentAlignment = Alignment.Center
            ) {
                Text(
                    text = uiState.uploadTipText,
                    color = MaterialTheme.colors.primary,
                    fontSize = 18.sp,
                    modifier = Modifier.clip(CardShape)
                        .background(MaterialTheme.colors.surface.copy(alpha = 0.9f))
                        .padding(16.dp)
                )
            }
        }
    }
}

/**
 * 计算父级路径
 */
private fun getParentPath(currentPath: String): String {
    return if (currentPath.contains(FILE_SPLIT) && currentPath.lastIndexOf(FILE_SPLIT) > 0) {
        currentPath.substringBeforeLast(FILE_SPLIT)
    } else {
        FILE_SPLIT
    }
}
