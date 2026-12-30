package me.newbieeming.screen.file

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ddmlib.IDevice
import kotlinx.coroutines.delay
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DetailField
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ApkMetadata
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DeviceFileMetadata
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceRootAccess
import me.newbieeming.ddmlib.FilePrivilegeMode
import me.newbieeming.ddmlib.SuFlavor
import me.newbieeming.ddmlib.readApkMetadata
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.screen.file.preview.FilePreviewManager
import me.newbieeming.screen.tasks.ApkActionRequest
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.ThemeBackdropLayer
import me.newbieeming.theme.ui.ThemeBackdropPlacement
import me.newbieeming.util.PreferencesUtil
import java.awt.AWTEvent
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.AWTEventListener
import java.awt.event.MouseEvent
import javax.swing.RootPaneContainer
import javax.swing.SwingUtilities

internal data class FilePathRequest(val device: IDevice, val path: String, val isDirectory: Boolean = false)

private const val MOUSE_BACK_BUTTON = 4
private const val MOUSE_FORWARD_BUTTON = 5
private const val FILE_BACKDROP_ALPHA = 0.46f
private const val SHORTCUT_GUIDE_DELAY_MS = 400L
private const val GRID_ZOOM_PERSIST_DEBOUNCE_MS = 350L
private const val GRID_ZOOM_HUD_DURATION_MS = 1000L
private val SIDEBAR_EXPANDED_WIDTH = 162.dp
private val SIDEBAR_COLLAPSED_WIDTH = 48.dp
private val SIDEBAR_BREAKPOINT = 760.dp
private val TOOLBAR_MEDIUM_BREAKPOINT = 660.dp
private val TOOLBAR_WIDE_BREAKPOINT = 900.dp
private val DETAILS_DOCK_BREAKPOINT = 960.dp
private val DETAILS_PANEL_WIDTH = 296.dp
private val LIST_DETAILS_BREAKPOINT = 460.dp
private val LIST_PERMISSIONS_BREAKPOINT = 620.dp
private val LIST_QUICK_ACTIONS_BREAKPOINT = 680.dp

private val quickDirectories = listOf(
    "/sdcard",
    "/sdcard/Download",
    "/sdcard/DCIM",
    "/data/local/tmp"
)

@Composable
internal fun FileScreen(
    pathRequest: FilePathRequest?,
    onPathHandled: (FilePathRequest) -> Unit,
    keyboard: FileKeyboard,
    onApkDrop: (ApkActionRequest) -> Unit,
    taskPaneOpen: Boolean = false,
    onCloseTaskPane: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    viewModel: FileViewModel = viewModel()
) {
    val device by DeviceManager.device.collectAsState()
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(viewModel) { viewModel.onPageOpened() }
    val target = device
    LaunchedEffect(viewModel, pathRequest, target, state.device) {
        val request = pathRequest ?: return@LaunchedEffect
        if (request.device !== target) onPathHandled(request)
        else if (state.device === request.device) {
            viewModel.openPath(request.path, request.device, request.isDirectory)
            onPathHandled(request)
        }
    }
    if (target == null || state.device !== target) EmptyScreen(onOpenSettings = onOpenSettings)
    else key(target) { FileBrowser(viewModel, state, target, keyboard, onApkDrop, taskPaneOpen, onCloseTaskPane) }
}

private data class FileBrowserKeyContext(
    val state: FileUiState,
    val sortedChildren: List<DeviceFileEntry>,
    val visiblePaths: List<String>,
    val inspected: DeviceFileEntry?,
    val editingPath: Boolean,
    val pathFocused: Boolean,
    val searchFocused: Boolean,
    val checkboxFocused: Boolean,
    val searchValue: TextFieldValue,
    val hasPrompt: Boolean,
    val hasInspectorDialog: Boolean,
    val gridColumns: Int,
    val onEditPath: (Boolean) -> Unit,
    val onFocusSearch: () -> Unit,
    val onFocusArea: () -> Unit,
    val onEvent: (FileUiEvent) -> Unit,
    val onUpdateInspected: (String?) -> Unit,
    val onOpenPreview: (DeviceFileEntry) -> Unit,
    val onResetGridZoom: () -> Unit
)

@Composable
private fun FileBrowser(
    viewModel: FileViewModel,
    state: FileUiState,
    device: IDevice,
    keyboard: FileKeyboard,
    onApkDrop: (ApkActionRequest) -> Unit,
    taskPaneOpen: Boolean,
    onCloseTaskPane: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val snackbar = LocalSnackbarHostState.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val areaFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }

    var editingPath by remember(state.parentPath) { mutableStateOf(false) }
    var pathFocused by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var checkboxFocused by remember { mutableStateOf(false) }
    var searchInput by remember(state.parentPath) { mutableStateOf(TextFieldValue()) }
    var prompt by remember { mutableStateOf<FilePrompt?>(null) }
    var inspectedPath by remember(state.parentPath) { mutableStateOf<String?>(null) }
    var showInspectorDialog by remember(state.parentPath) { mutableStateOf(false) }
    var sortState by remember { mutableStateOf(FileSortState()) }
    var sidebarExpanded by remember {
        mutableStateOf(PreferencesUtil.get(PreferencesUtil.PREFERENCES_FILE_SIDEBAR_EXPANDED, true))
    }
    var gridZoom by remember { mutableStateOf(PreferencesUtil.getFileGridIconScale()) }
    var zoomHudTrigger by remember { mutableStateOf(0) }
    var showZoomHud by remember { mutableStateOf(false) }
    var zoomDirty by remember { mutableStateOf(false) }
    var gridColumns by remember { mutableStateOf(1) }
    val showSelectionBar = state.hasSelection || state.isSelectionMode

    val sortedChildren = remember(state.children, sortState) { sortFileEntries(state.children, sortState) }
    val visiblePaths = remember(sortedChildren) { sortedChildren.map { it.absolutePath } }
    val previewSiblings = remember(sortedChildren) { sortedChildren.filterNot { it.isDirectory } }
    val inspected = sortedChildren.firstOrNull { it.absolutePath == inspectedPath }
    val canModify = !state.isPermissionDenied && !state.isSwitchingPrivilege

    val openPreview: (DeviceFileEntry) -> Unit = { target ->
        if (!target.isDirectory) {
            FilePreviewManager.open(device, target, previewSiblings, state.activeSuFlavor)
        }
    }
    val clearInspector: () -> Unit = {
        inspectedPath = null
        showInspectorDialog = false
    }
    val dispatchEvent: (FileUiEvent) -> Unit = { event ->
        if (event is FileUiEvent.UI.ClearSelection ||
            event is FileUiEvent.UI.ToggleSelectionMode ||
            event is FileUiEvent.UI.EnterSelectionMode ||
            event is FileUiEvent.UI.SelectAllFiles
        ) {
            clearInspector()
        }
        viewModel.onEvent(event)
    }
    val updateGridZoom: (Float) -> Unit = { next ->
        val clamped = clampGridZoom(next)
        if (clamped != gridZoom) {
            gridZoom = clamped
            zoomDirty = true
        }
        zoomHudTrigger++
    }
    val handleLongPress: (DeviceFileEntry) -> Unit = { entry ->
        areaFocus.requestFocus()
        clearInspector()
        viewModel.onEvent(FileUiEvent.UI.EnterSelectionMode(entry.absolutePath))
    }
    val handlePrimaryClick: (DeviceFileEntry, Boolean, Boolean) -> Unit = { entry, shiftHeld, shortcutHeld ->
        areaFocus.requestFocus()
        when {
            shiftHeld -> {
                clearInspector()
                viewModel.onEvent(
                    FileUiEvent.UI.SelectRange(entry.absolutePath, visiblePaths, additive = shortcutHeld)
                )
            }
            shortcutHeld || state.isSelectionMode -> {
                clearInspector()
                viewModel.onEvent(FileUiEvent.UI.ToggleItemSelection(entry.absolutePath))
            }
            else -> {
                viewModel.onEvent(FileUiEvent.UI.SelectSingle(entry.absolutePath))
                inspectedPath = entry.absolutePath
            }
        }
    }
    val handleDoubleClick: (DeviceFileEntry) -> Unit = { entry ->
        if (entry.isDirectory) {
            viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath(entry.absolutePath))
        } else {
            openPreview(entry)
        }
    }

    val searchValue = searchInput.takeIf { it.text == state.filterStr }
        ?: TextFieldValue(state.filterStr, TextRange(state.filterStr.length))
    val windowInfo = LocalWindowInfo.current
    val modifierHeld = windowInfo.isWindowFocused && windowInfo.keyboardModifiers.hasFileShortcutModifier()
    val showShortcuts by produceState(false, modifierHeld) {
        value = false
        if (modifierHeld) {
            delay(SHORTCUT_GUIDE_DELAY_MS)
            value = true
        }
    }

    LaunchedEffect(zoomHudTrigger) {
        if (zoomHudTrigger <= 0) return@LaunchedEffect
        showZoomHud = true
        delay(GRID_ZOOM_HUD_DURATION_MS)
        showZoomHud = false
    }
    LaunchedEffect(gridZoom, zoomDirty) {
        if (!zoomDirty) return@LaunchedEffect
        delay(GRID_ZOOM_PERSIST_DEBOUNCE_MS)
        PreferencesUtil.setFileGridIconScale(gridZoom)
    }

    val previewKey by rememberUpdatedState<(KeyEvent) -> Boolean>({ event ->
        handleFileBrowserKeyDown(
            event = event,
            context = FileBrowserKeyContext(
                state = state,
                sortedChildren = sortedChildren,
                visiblePaths = visiblePaths,
                inspected = inspected,
                editingPath = editingPath,
                pathFocused = pathFocused,
                searchFocused = searchFocused,
                checkboxFocused = checkboxFocused,
                searchValue = searchValue,
                hasPrompt = prompt != null,
                hasInspectorDialog = showInspectorDialog,
                gridColumns = gridColumns,
                onEditPath = { editingPath = it },
                onFocusSearch = { searchFocus.requestFocus() },
                onFocusArea = { areaFocus.requestFocus() },
                onEvent = dispatchEvent,
                onUpdateInspected = { path ->
                    inspectedPath = path
                    if (path == null) showInspectorDialog = false
                },
                onOpenPreview = openPreview,
                onResetGridZoom = { updateGridZoom(GRID_ZOOM_DEFAULT) }
            )
        )
    })
    val unhandledKey by rememberUpdatedState<(KeyEvent) -> Boolean>({ event ->
        if (event.type == KeyEventType.KeyDown && event.hasFileShortcutModifier() && event.key == Key.C &&
            !pathFocused && !searchFocused && prompt == null && !showInspectorDialog
        ) {
            viewModel.onEvent(FileUiEvent.UI.CopyPath(state.parentPath))
            true
        } else false
    })
    DisposableEffect(keyboard) {
        val preview: (KeyEvent) -> Boolean = { previewKey(it) }
        val unhandled: (KeyEvent) -> Boolean = { unhandledKey(it) }
        keyboard.preview = preview
        keyboard.unhandled = unhandled
        onDispose {
            if (keyboard.preview === preview) {
                keyboard.preview = null
                keyboard.unhandled = null
            }
        }
    }

    val density = LocalDensity.current.density
    var fileAreaBounds by remember { mutableStateOf<Rect?>(null) }
    val handleMouseSideButton by rememberUpdatedState<(MouseEvent) -> Unit>({ mouseEvent ->
        if (!windowInfo.isWindowFocused || pathFocused || searchFocused) return@rememberUpdatedState
        val component = mouseEvent.component ?: return@rememberUpdatedState
        val sourceWindow = component as? Window ?: SwingUtilities.getWindowAncestor(component) ?: return@rememberUpdatedState
        if (!sourceWindow.isFocused || FilePreviewManager.isPreviewWindow(sourceWindow)) return@rememberUpdatedState
        val area = fileAreaBounds ?: return@rememberUpdatedState
        val contentRoot = (sourceWindow as? RootPaneContainer)?.contentPane ?: sourceWindow
        val localPoint = SwingUtilities.convertPoint(component, mouseEvent.point, contentRoot)
        if (!area.contains(Offset(localPoint.x * density, localPoint.y * density))) return@rememberUpdatedState
        when (mouseEvent.button) {
            MOUSE_BACK_BUTTON -> viewModel.onEvent(FileUiEvent.Navigation.GoBack)
            MOUSE_FORWARD_BUTTON -> viewModel.onEvent(FileUiEvent.Navigation.GoForward)
        }
    })
    DisposableEffect(Unit) {
        val listener = AWTEventListener { event ->
            val mouseEvent = event as? MouseEvent ?: return@AWTEventListener
            if (mouseEvent.id != MouseEvent.MOUSE_PRESSED) return@AWTEventListener
            if (mouseEvent.button == MOUSE_BACK_BUTTON || mouseEvent.button == MOUSE_FORWARD_BUTTON) {
                handleMouseSideButton(mouseEvent)
            }
        }
        val toolkit = Toolkit.getDefaultToolkit()
        toolkit.addAWTEventListener(listener, AWTEvent.MOUSE_EVENT_MASK)
        onDispose { toolkit.removeAWTEventListener(listener) }
    }

    LaunchedEffect(showSelectionBar) {
        // 切换常规工具栏与上下文选择栏时，将焦点收回主区域避免快捷键失效
        if (!editingPath && !searchFocused && prompt == null && !showInspectorDialog) {
            areaFocus.requestFocus()
        }
    }
    LaunchedEffect(prompt, showInspectorDialog) {
        if (prompt == null && !showInspectorDialog && !editingPath && !searchFocused) {
            areaFocus.requestFocus()
        }
    }
    LaunchedEffect(state.parentPath) {
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
        if (!editingPath && !searchFocused) {
            areaFocus.requestFocus()
        }
    }
    LaunchedEffect(state.focusedFilePath, state.viewMode) {
        val targetPath = state.focusedFilePath
            ?: visiblePaths.firstOrNull { it in state.selectedFilePaths }
            ?: return@LaunchedEffect
        val index = visiblePaths.indexOf(targetPath)
        if (index < 0) return@LaunchedEffect
        ensureFocusedItemVisible(state.viewMode, index, listState, gridState)
    }
    LaunchedEffect(taskPaneOpen) {
        if (taskPaneOpen) {
            inspectedPath = null
            showInspectorDialog = false
        }
    }
    LaunchedEffect(state.toast) {
        if (state.toast.isNotEmpty()) {
            snackbar.showSnackbar(state.toast)
            if (viewModel.uiState.value.toast == state.toast) viewModel.onEvent(FileUiEvent.UI.Toast(""))
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(tokens.canvas)
            .onGloballyPositioned { fileAreaBounds = it.boundsInRoot() }
            .dragAndDropTarget(::acceptsFileDrop, rememberFileDropTarget(viewModel, state, onApkDrop))
            .focusRequester(areaFocus)
            .focusable()
    ) {
        val availableWidth = maxWidth
        val widthTier = when {
            availableWidth >= TOOLBAR_WIDE_BREAKPOINT -> ToolbarWidthTier.Wide
            availableWidth >= TOOLBAR_MEDIUM_BREAKPOINT -> ToolbarWidthTier.Medium
            else -> ToolbarWidthTier.Narrow
        }
        val showSidebar = availableWidth >= SIDEBAR_BREAKPOINT
        val sidebarCollapsed = showSidebar && !sidebarExpanded
        val sidebarWidth = if (sidebarCollapsed) SIDEBAR_COLLAPSED_WIDTH else SIDEBAR_EXPANDED_WIDTH
        val dockDetails = availableWidth >= DETAILS_DOCK_BREAKPOINT && !taskPaneOpen
        val showDetails = dockDetails && inspected != null
        val tableWidth = availableWidth -
            (if (showSidebar) sidebarWidth + 1.dp else 0.dp) -
            (if (showDetails) DETAILS_PANEL_WIDTH + 1.dp else 0.dp)
        val showDetailsColumns = tableWidth >= LIST_DETAILS_BREAKPOINT
        val showPermissions = tableWidth >= LIST_PERMISSIONS_BREAKPOINT
        val showQuickActions = tableWidth >= LIST_QUICK_ACTIONS_BREAKPOINT

        LaunchedEffect(dockDetails) {
            if (dockDetails) showInspectorDialog = false
        }

        val onInspectEntry: (DeviceFileEntry) -> Unit = { entry ->
            if (taskPaneOpen) onCloseTaskPane()
            inspectedPath = entry.absolutePath
            if (!dockDetails) showInspectorDialog = true
        }
        val details: @Composable (DeviceFileEntry) -> Unit = { entry ->
            FileInspector(
                entry = entry,
                device = device,
                suFlavor = state.activeSuFlavor,
                onClose = {
                    inspectedPath = null
                    showInspectorDialog = false
                },
                onDownload = {
                    viewModel.onFileOperation(FileUiEvent.FileOperation.DownloadFiles(listOf(entry)), state)
                },
                onCopy = { viewModel.onEvent(FileUiEvent.UI.CopyPath(entry.absolutePath)) }
            )
        }

        Column(Modifier.fillMaxSize()) {
            FileHeader(
                state = state,
                widthTier = widthTier,
                showFavoritesButton = !showSidebar,
                editingPath = editingPath,
                onEditPath = { editingPath = it },
                onPathFocus = { pathFocused = it },
                searchFocus = searchFocus,
                searchValue = searchValue,
                onSearchChange = {
                    searchInput = it
                    if (it.text != state.filterStr) viewModel.onEvent(FileUiEvent.UI.UpdateFilter(it.text))
                },
                onSearchFocus = { searchFocused = it },
                onEvent = dispatchEvent,
                onOperation = { viewModel.onFileOperation(it, state) },
                onPreview = openPreview,
                onPrompt = { prompt = it },
                sidebarExpanded = sidebarExpanded,
                onToggleSidebar = if (showSidebar) {
                    {
                        val next = !sidebarExpanded
                        sidebarExpanded = next
                        PreferencesUtil.set(PreferencesUtil.PREFERENCES_FILE_SIDEBAR_EXPANDED, next)
                    }
                } else null
            )
            Box(Modifier.fillMaxWidth().height(2.dp), contentAlignment = Alignment.BottomCenter) {
                if (state.isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = tokens.accent,
                        trackColor = tokens.rule
                    )
                } else {
                    HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                }
            }

            Row(Modifier.fillMaxWidth().weight(1f)) {
                if (showSidebar) {
                    FileSidebar(
                        parentPath = state.parentPath,
                        favorites = state.favorites,
                        collapsed = sidebarCollapsed,
                        onNavigatePath = { viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath(it)) },
                        onNavigateFavorite = { viewModel.onEvent(FileUiEvent.Navigation.NavigateToFavorite(it)) },
                        onRemoveFavorite = { viewModel.onEvent(FileUiEvent.Favorites.ToggleFavorite(it)) }
                    )
                    VerticalDivider(thickness = 1.dp, color = tokens.rule)
                }

                Box(Modifier.weight(1f).fillMaxHeight()) {
                    ThemeBackdropLayer(
                        tokens = tokens,
                        placement = ThemeBackdropPlacement.Full,
                        modifier = Modifier.fillMaxSize(),
                        alphaScale = FILE_BACKDROP_ALPHA
                    )
                    Column(Modifier.fillMaxSize()) {
                        if (state.privilegeMode == FilePrivilegeMode.Su) {
                            SuModeBanner(
                                suLabel = state.activeSuFlavor?.displayName ?: "su",
                                onExitSu = { viewModel.onEvent(FileUiEvent.Privilege.DisableSuMode) }
                            )
                        }
                        if (sortedChildren.isEmpty()) {
                            if (!state.isLoading) {
                                FileEmptyState(state, viewModel::onEvent, onUpload = {
                                    viewModel.onFileOperation(FileUiEvent.FileOperation.Imported, state)
                                })
                            }
                        } else if (state.viewMode == FileViewMode.Grid) {
                            FileGridSortBar(
                                totalCount = sortedChildren.size,
                                sort = sortState,
                                onSortChange = { sortState = toggleFileSort(sortState, it) }
                            )
                            FileGridView(
                                entries = sortedChildren,
                                gridState = gridState,
                                zoom = gridZoom,
                                showZoomHud = showZoomHud,
                                selectedPaths = state.selectedFilePaths,
                                focusedPath = state.focusedFilePath,
                                isSelectionMode = state.isSelectionMode,
                                favorites = state.favorites,
                                canModify = canModify,
                                onWheelZoom = { deltaY -> updateGridZoom(applyGridWheelZoom(gridZoom, deltaY)) },
                                onColumnCountChange = { gridColumns = it },
                                onPrimaryClick = handlePrimaryClick,
                                onDoubleClick = handleDoubleClick,
                                onLongPress = handleLongPress,
                                onToggleCheckbox = { entry ->
                                    if (!checkboxFocused) areaFocus.requestFocus()
                                    clearInspector()
                                    viewModel.onEvent(FileUiEvent.UI.ToggleItemSelection(entry.absolutePath))
                                },
                                onCheckboxFocusChange = { checkboxFocused = it },
                                onEvent = dispatchEvent,
                                onOperation = { viewModel.onFileOperation(it, state) },
                                onInspect = onInspectEntry,
                                onPreview = openPreview,
                                onRename = { entry -> prompt = FilePrompt.Name(state, entry) },
                                onDelete = { entry -> prompt = FilePrompt.Delete(state, listOf(entry)) },
                                modifier = Modifier.fillMaxWidth().weight(1f)
                            )
                        } else {
                            FileColumnLabels(
                                showDetailsColumns = showDetailsColumns,
                                showPermissions = showPermissions,
                                showQuickActions = showQuickActions,
                                selecting = state.isSelectionMode,
                                sort = sortState,
                                onSortChange = { sortState = toggleFileSort(sortState, it) }
                            )
                            Box(Modifier.fillMaxWidth().weight(1f)) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    itemsIndexed(sortedChildren, key = { _, entry -> entry.absolutePath }) { index, entry ->
                                        FileContent(
                                            file = entry,
                                            showDetailsColumns = showDetailsColumns,
                                            showPermissions = showPermissions,
                                            showQuickActions = showQuickActions,
                                            selecting = state.isSelectionMode,
                                            selected = entry.absolutePath in state.selectedFilePaths,
                                            focused = entry.absolutePath == state.focusedFilePath,
                                            inspected = showDetails && entry.absolutePath == inspectedPath,
                                            favorite = entry.absolutePath in state.favorites,
                                            canModify = canModify,
                                            onPrimaryClick = { shift, shortcut -> handlePrimaryClick(entry, shift, shortcut) },
                                            onDoubleClick = { handleDoubleClick(entry) },
                                            onLongPress = { handleLongPress(entry) },
                                            onToggleCheckbox = {
                                                if (!checkboxFocused) areaFocus.requestFocus()
                                                clearInspector()
                                                viewModel.onEvent(FileUiEvent.UI.ToggleItemSelection(entry.absolutePath))
                                            },
                                            onCheckboxFocusChange = { checkboxFocused = it },
                                            onEvent = dispatchEvent,
                                            onOperation = { viewModel.onFileOperation(it, state) },
                                            onInspect = { onInspectEntry(entry) },
                                            onPreview = { openPreview(entry) },
                                            onRename = { prompt = FilePrompt.Name(state, entry) },
                                            onDelete = { prompt = FilePrompt.Delete(state, listOf(entry)) }
                                        )
                                        if (index < sortedChildren.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(
                                                    start = fileListStartInset + fileRowHorizontalPadding,
                                                    end = fileListEndInset + fileRowHorizontalPadding
                                                ),
                                                thickness = 1.dp,
                                                color = tokens.rule.copy(alpha = if (tokens.isDark) 0.32f else 0.45f)
                                            )
                                        }
                                    }
                                }
                                VerticalScrollbar(
                                    adapter = rememberScrollbarAdapter(listState),
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .fillMaxHeight()
                                        .padding(vertical = 6.dp, horizontal = 3.dp)
                                )
                            }
                        }
                    }
                }

                if (dockDetails && inspected != null) {
                    VerticalDivider(thickness = 1.dp, color = tokens.rule)
                    Surface(
                        modifier = Modifier.width(DETAILS_PANEL_WIDTH).fillMaxHeight(),
                        color = tokens.panel
                    ) {
                        details(inspected)
                    }
                }
            }
        }

        if (!dockDetails && showInspectorDialog && !taskPaneOpen && inspected != null) {
            Dialog(onDismissRequest = { showInspectorDialog = false }) {
                Surface(
                    modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(max = 560.dp),
                    shape = RoundedCornerShape(tokens.surfaceRadius),
                    color = tokens.panel,
                    border = BorderStroke(1.dp, tokens.rule)
                ) {
                    details(inspected)
                }
            }
        }
        if (modifierHeld && showShortcuts && prompt == null && !showInspectorDialog && !showZoomHud) {
            FileShortcutGuide(Modifier.align(Alignment.BottomEnd).padding(16.dp).heightIn(max = maxHeight * 0.7f))
        }
        if (state.isDragging) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
                shape = RoundedCornerShape(tokens.surfaceRadius),
                color = tokens.accentSoft,
                contentColor = tokens.ink,
                border = BorderStroke(1.dp, tokens.accent)
            ) {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.UploadFile, null, tint = tokens.accent)
                    Text(state.uploadTipText, style = MaterialTheme.typography.titleSmall, color = tokens.ink)
                }
            }
        }
    }

    prompt?.let { value ->
        FilePromptDialog(value, onDismiss = { prompt = null }) { event ->
            prompt = null
            viewModel.onFileOperation(event, value.directory)
        }
    }
}

private fun toggleFileSort(current: FileSortState, clicked: FileSortColumn): FileSortState =
    if (current.column == clicked) {
        current.copy(ascending = !current.ascending)
    } else {
        FileSortState(clicked, ascending = clicked == FileSortColumn.Name)
    }

private suspend fun ensureFocusedItemVisible(
    viewMode: FileViewMode,
    index: Int,
    listState: LazyListState,
    gridState: LazyGridState
) {
    if (viewMode == FileViewMode.Grid) {
        val visible = gridState.layoutInfo.visibleItemsInfo.any { it.index == index }
        if (!visible) gridState.animateScrollToItem(index)
    } else {
        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == index }
        if (!visible) listState.animateScrollToItem(index)
    }
}

private fun handleFileBrowserKeyDown(event: KeyEvent, context: FileBrowserKeyContext): Boolean {
    if (event.type != KeyEventType.KeyDown || context.hasPrompt || context.hasInspectorDialog) return false
    val shortcut = event.hasFileShortcutModifier()
    val showSelectionBar = context.state.hasSelection || context.state.isSelectionMode
    if (handleGlobalShortcutKey(event, shortcut, showSelectionBar, context)) return true
    if (context.pathFocused || context.searchFocused) return false
    return handleBrowserContentKey(event, shortcut, showSelectionBar, context)
}

private fun handleGlobalShortcutKey(
    event: KeyEvent,
    shortcut: Boolean,
    showSelectionBar: Boolean,
    context: FileBrowserKeyContext
): Boolean {
    val copyCollapsedSearch = shortcut && event.key == Key.C &&
        context.searchFocused && context.searchValue.selection.collapsed
    return when {
        shortcut && event.key == Key.L -> {
            context.onEditPath(true)
            true
        }
        !showSelectionBar && shortcut && event.key == Key.F -> {
            context.onFocusSearch()
            true
        }
        event.key == Key.F5 || (shortcut && event.key == Key.R) -> {
            context.onEvent(FileUiEvent.Navigation.Refresh)
            true
        }
        copyCollapsedSearch -> {
            context.onEvent(FileUiEvent.UI.CopyPath(context.state.parentPath))
            true
        }
        event.key == Key.Escape -> handleEscapeKey(context)
        else -> false
    }
}

private fun handleEscapeKey(context: FileBrowserKeyContext): Boolean {
    return when {
        context.editingPath || context.pathFocused -> {
            context.onEditPath(false)
            context.onFocusArea()
            true
        }
        context.searchFocused -> {
            context.onFocusArea()
            true
        }
        context.state.hasSelection || context.state.isSelectionMode -> {
            context.onEvent(FileUiEvent.UI.ClearSelection)
            context.onUpdateInspected(null)
            true
        }
        context.inspected != null -> {
            context.onUpdateInspected(null)
            true
        }
        context.state.filterStr.isNotEmpty() -> {
            context.onEvent(FileUiEvent.UI.UpdateFilter(""))
            true
        }
        else -> {
            context.onEvent(FileUiEvent.Navigation.NavigateToPath(parentDirectory(context.state.parentPath)))
            true
        }
    }
}

private fun handleBrowserContentKey(
    event: KeyEvent,
    shortcut: Boolean,
    showSelectionBar: Boolean,
    context: FileBrowserKeyContext
): Boolean {
    if (shortcut && event.key == Key.A) {
        context.onEvent(FileUiEvent.UI.SelectAllFiles)
        return true
    }
    if (shortcut && event.key == Key.V) {
        context.onEvent(FileUiEvent.Navigation.JumpToClipboardPath)
        return true
    }
    if (shortcut && context.state.viewMode == FileViewMode.Grid &&
        (event.key == Key.Zero || event.key == Key.NumPad0)
    ) {
        context.onResetGridZoom()
        return true
    }
    val arrowDelta = resolveArrowDelta(event.key, context.state.viewMode, context.gridColumns)
    if (arrowDelta != null) {
        val targetPath = FileSelectionLogic.resolveMovedFocusPath(
            context.state.selectionSnapshot(),
            context.visiblePaths,
            arrowDelta
        ) ?: return true
        val extendRange = event.isShiftPressed
        val additive = extendRange && shortcut
        val focusOnly = shortcut && !extendRange
        context.onEvent(
            FileUiEvent.UI.MoveFocus(
                targetPath = targetPath,
                extendRange = extendRange,
                focusOnly = focusOnly,
                visiblePaths = context.visiblePaths,
                additive = additive
            )
        )
        if (extendRange) {
            context.onUpdateInspected(null)
        } else if (!focusOnly) {
            context.onUpdateInspected(targetPath)
        }
        return true
    }
    return handleActionOrFilterKey(event, shortcut, showSelectionBar, context)
}

private fun handleActionOrFilterKey(
    event: KeyEvent,
    shortcut: Boolean,
    showSelectionBar: Boolean,
    context: FileBrowserKeyContext
): Boolean {
    if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
        val target = resolveFocusedEntry(context) ?: return false
        if (target.isDirectory) {
            context.onEvent(FileUiEvent.Navigation.NavigateToPath(target.absolutePath))
        } else {
            context.onOpenPreview(target)
        }
        return true
    }
    if (event.key == Key.Spacebar) {
        return handleSpaceKey(event, shortcut, context)
    }
    if (event.key == Key.Backspace) {
        if (context.state.filterStr.isNotEmpty()) {
            context.onEvent(FileUiEvent.UI.UpdateFilter(context.state.filterStr.dropLast(1)))
        } else {
            context.onEvent(FileUiEvent.Navigation.NavigateToPath(parentDirectory(context.state.parentPath)))
        }
        return true
    }
    val isAlphaNumeric = event.key.keyCode in Key.A.keyCode..Key.Z.keyCode ||
        event.key.keyCode in Key.Zero.keyCode..Key.Nine.keyCode
    if (!showSelectionBar && !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed && isAlphaNumeric) {
        context.onEvent(
            FileUiEvent.UI.UpdateFilter(context.state.filterStr + Char(event.key.nativeKeyCode).lowercase())
        )
        context.onFocusSearch()
        return true
    }
    return false
}

private fun handleSpaceKey(event: KeyEvent, shortcut: Boolean, context: FileBrowserKeyContext): Boolean {
    if (shortcut && !event.isShiftPressed && !event.isAltPressed) {
        val focusedPath = context.state.focusedFilePath ?: context.inspected?.absolutePath ?: return false
        context.onEvent(FileUiEvent.UI.ToggleItemSelection(focusedPath))
        return true
    }
    if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed || event.isShiftPressed) {
        return false
    }
    // 勾选框自身持有焦点时交还系统处理空格勾选
    if (context.checkboxFocused) return false
    if (context.state.selectedFilePaths.size > 1) return false
    val target = resolveFocusedEntry(context) ?: return false
    if (target.isDirectory) return false
    context.onOpenPreview(target)
    return true
}

private fun resolveArrowDelta(key: Key, viewMode: FileViewMode, gridColumns: Int): Int? = when (viewMode) {
    FileViewMode.List -> when (key) {
        Key.DirectionUp -> -1
        Key.DirectionDown -> 1
        else -> null
    }
    FileViewMode.Grid -> when (key) {
        Key.DirectionUp -> -gridColumns.coerceAtLeast(1)
        Key.DirectionDown -> gridColumns.coerceAtLeast(1)
        Key.DirectionLeft -> -1
        Key.DirectionRight -> 1
        else -> null
    }
}

private fun resolveFocusedEntry(context: FileBrowserKeyContext): DeviceFileEntry? {
    val focusedPath = context.state.focusedFilePath
    if (focusedPath != null) {
        context.sortedChildren.firstOrNull { it.absolutePath == focusedPath }?.let { return it }
    }
    val singleSelected = context.state.selectedFilePaths.singleOrNull()
    if (singleSelected != null) {
        context.sortedChildren.firstOrNull { it.absolutePath == singleSelected }?.let { return it }
    }
    return context.inspected
}

@Composable
private fun FileSidebar(
    parentPath: String,
    favorites: List<String>,
    collapsed: Boolean,
    onNavigatePath: (String) -> Unit,
    onNavigateFavorite: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val icons = tokens.fileIcons
    val displayLabels = remember(favorites) {
        disambiguateSidebarLabels(quickDirectories + favorites)
    }

    Column(
        modifier = Modifier
            .width(if (collapsed) SIDEBAR_COLLAPSED_WIDTH else SIDEBAR_EXPANDED_WIDTH)
            .fillMaxHeight()
            .background(tokens.panel)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
        horizontalAlignment = if (collapsed) Alignment.CenterHorizontally else Alignment.Start
    ) {
        if (!collapsed) SidebarSectionLabel(uiString("file.quickDirs"))
        quickDirectories.forEach { path ->
            val (dirIcon, dirTint) = quickDirectoryIcon(path, icons)
            SidebarItemRow(
                label = displayLabels[path] ?: path,
                tooltip = path,
                active = parentPath == path,
                collapsed = collapsed,
                leadingIcon = {
                    Icon(dirIcon, contentDescription = null, tint = dirTint, modifier = Modifier.size(16.dp))
                },
                onClick = { onNavigatePath(path) }
            )
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = tokens.rule,
            modifier = Modifier.padding(horizontal = if (collapsed) 8.dp else 0.dp, vertical = 8.dp)
        )
        if (!collapsed) SidebarSectionLabel(uiString("favorites.title"))
        FavoriteSidebarItems(
            favorites = favorites,
            displayLabels = displayLabels,
            parentPath = parentPath,
            collapsed = collapsed,
            favoriteTint = icons.favorite,
            onNavigateFavorite = onNavigateFavorite,
            onRemoveFavorite = onRemoveFavorite
        )
    }
}

private fun quickDirectoryIcon(path: String, icons: me.newbieeming.theme.FileIconPalette) = when (path) {
    "/sdcard/Download" -> Icons.Outlined.Download to icons.apk
    "/sdcard/DCIM" -> Icons.Outlined.PhotoLibrary to icons.image
    "/data/local/tmp" -> Icons.Outlined.Terminal to icons.code
    else -> Icons.Filled.Folder to icons.folder
}

@Composable
private fun SidebarSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = LocalDesktopTokens.current.muted,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

@Composable
private fun FavoriteSidebarItems(
    favorites: List<String>,
    displayLabels: Map<String, String>,
    parentPath: String,
    collapsed: Boolean,
    favoriteTint: Color,
    onNavigateFavorite: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit
) {
    if (favorites.isEmpty()) {
        if (!collapsed) {
            Text(
                text = uiString("favorites.empty"),
                fontSize = 12.sp,
                color = LocalDesktopTokens.current.muted,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        return
    }
    favorites.forEach { path ->
        SidebarItemRow(
            label = displayLabels[path] ?: path,
            tooltip = path,
            active = parentPath == path,
            collapsed = collapsed,
            leadingIcon = {
                Icon(Icons.Filled.Star, contentDescription = null, tint = favoriteTint, modifier = Modifier.size(15.dp))
            },
            trailingRemove = if (collapsed) null else { { onRemoveFavorite(path) } },
            onClick = { onNavigateFavorite(path) }
        )
    }
}

@Composable
private fun SidebarItemRow(
    label: String,
    tooltip: String,
    active: Boolean,
    collapsed: Boolean = false,
    leadingIcon: @Composable () -> Unit,
    trailingRemove: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    val bg = when {
        active -> tokens.accentSoft
        hovered -> tokens.controlFill
        else -> Color.Transparent
    }
    FileTooltip(tooltip) {
        if (collapsed) {
            CollapsedSidebarIcon(bg, shape, interactionSource, leadingIcon, onClick)
        } else {
            ExpandedSidebarRow(label, active, hovered, bg, shape, interactionSource, leadingIcon, trailingRemove, onClick)
        }
    }
}

@Composable
private fun CollapsedSidebarIcon(
    background: Color,
    shape: RoundedCornerShape,
    interactionSource: MutableInteractionSource,
    leadingIcon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .size(32.dp)
            .clip(shape)
            .background(background)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        leadingIcon()
    }
}

@Composable
private fun ExpandedSidebarRow(
    label: String,
    active: Boolean,
    hovered: Boolean,
    background: Color,
    shape: RoundedCornerShape,
    interactionSource: MutableInteractionSource,
    leadingIcon: @Composable () -> Unit,
    trailingRemove: (() -> Unit)?,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(shape)
            .background(background)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        leadingIcon()
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            color = if (active || hovered) tokens.ink else tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingRemove != null) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape((tokens.controlRadius / 2).coerceAtLeast(2.dp)))
                    .clickable(onClick = trailingRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = uiString("favorites.cancel"),
                    tint = if (hovered) tokens.ink else tokens.muted.copy(alpha = 0.65f),
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

internal fun disambiguateSidebarLabels(paths: List<String>): Map<String, String> {
    val unique = paths.distinct()
    val segmentsByPath = unique.associateWith { path ->
        path.trim('/').split('/').filter(String::isNotEmpty)
    }
    val depthByPath = unique.associateWith { 1 }.toMutableMap()

    fun labelFor(path: String): String {
        val segments = segmentsByPath.getValue(path)
        if (segments.isEmpty()) return "/"
        val depth = depthByPath.getValue(path)
        return if (depth > segments.size) {
            "/" + segments.joinToString("/")
        } else {
            segments.takeLast(depth).joinToString("/")
        }
    }

    while (true) {
        val collisions = unique.groupBy(::labelFor).values.filter { it.size > 1 }
        var expanded = false
        for (group in collisions) {
            for (path in group) {
                val maxDepth = segmentsByPath.getValue(path).size + 1
                if (depthByPath.getValue(path) < maxDepth) {
                    depthByPath[path] = depthByPath.getValue(path) + 1
                    expanded = true
                }
            }
        }
        if (!expanded) break
    }
    return unique.associateWith(::labelFor)
}

private fun sortFileEntries(
    entries: List<DeviceFileEntry>,
    sort: FileSortState
): List<DeviceFileEntry> {
    val comparator = Comparator<DeviceFileEntry> { a, b ->
        val groupCmp = b.isDirectory.compareTo(a.isDirectory)
        if (groupCmp != 0) return@Comparator groupCmp
        val cmp = when (sort.column) {
            FileSortColumn.Name -> {
                val ci = a.name.compareTo(b.name, ignoreCase = true)
                if (ci != 0) ci else a.name.compareTo(b.name)
            }
            FileSortColumn.Size -> {
                val aSize = if (a.isDirectory) -1L else (a.size.toLongOrNull() ?: -1L)
                val bSize = if (b.isDirectory) -1L else (b.size.toLongOrNull() ?: -1L)
                aSize.compareTo(bSize)
            }
            FileSortColumn.Modified -> "${a.date} ${a.time}".compareTo("${b.date} ${b.time}")
        }
        val directed = if (sort.ascending) cmp else -cmp
        if (directed != 0) directed else a.name.compareTo(b.name, ignoreCase = true)
    }
    return entries.sortedWith(comparator)
}

@Composable
private fun FileInspector(
    entry: DeviceFileEntry,
    device: IDevice,
    suFlavor: SuFlavor?,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onCopy: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val (iconVector, iconTint) = fileSemanticIcon(entry, tokens)
    val metadata = key(entry.absolutePath, suFlavor) {
        val result by produceState<DeviceFileMetadata?>(null, entry, suFlavor) {
            value = DeviceRootAccess.fileMetadata(device, entry.absolutePath, suFlavor)
        }
        result
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = uiString(fileKindKey(entry.type)),
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = entry.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, uiString("action.close"), tint = tokens.muted, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val btnShape = RoundedCornerShape(tokens.controlRadius)
            Surface(
                modifier = Modifier
                    .height(30.dp)
                    .clip(btnShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onDownload),
                shape = btnShape,
                color = tokens.accent,
                contentColor = tokens.onAccent
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(15.dp))
                    Text(uiString("file.download"), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            Surface(
                modifier = Modifier
                    .height(30.dp)
                    .clip(btnShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onCopy),
                shape = btnShape,
                color = tokens.controlFill,
                contentColor = tokens.ink,
                border = BorderStroke(1.dp, tokens.rule)
            ) {
                Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text(uiString("file.copyPath"), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)

        val scrollState = rememberScrollState()
        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scrollState).padding(top = 12.dp, bottom = 12.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DetailField(uiString("file.path"), entry.absolutePath)
                DetailField(uiString("file.type"), uiString(fileKindKey(entry.type)))
                if (!entry.isDirectory) {
                    val size = metadata?.size ?: entry.size.toLongOrNull()
                    DetailField(
                        uiString("file.column.size"),
                        size?.let {
                            if (it < 1024L) fileSize(it)
                            else "${fileSize(it)} · ${uiString("file.bytes", it)}"
                        }.orEmpty()
                    )
                }
                if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                    key(entry.absolutePath) { ApkDetails(entry, device) }
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                Text(
                    uiString("file.metadata"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink
                )
                val mode = listOfNotNull(entry.permissions, metadata?.mode).joinToString(" · ")
                DetailField(uiString("file.permissions"), mode)
                DetailField(uiString("file.column.modified"), metadata?.modifiedAt ?: "${entry.date} ${entry.time}".trim())
                if (metadata != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DetailField(uiString("file.owner"), metadata.owner, Modifier.weight(1f))
                        DetailField(uiString("file.group"), metadata.group, Modifier.weight(1f))
                    }
                    DetailField(uiString("file.accessedAt"), metadata.accessedAt)
                    DetailField(uiString("file.changedAt"), metadata.changedAt)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DetailField(uiString("file.inode"), metadata.inode, Modifier.weight(1f))
                        DetailField(uiString("file.links"), metadata.links, Modifier.weight(1f))
                    }
                }
            }
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(scrollState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun ApkDetails(entry: DeviceFileEntry, device: IDevice) {
    val tokens = LocalDesktopTokens.current
    var loading by remember(entry) { mutableStateOf(true) }
    val apk by produceState<ApkMetadata?>(null, entry) {
        value = readApkMetadata(device, entry.absolutePath, allowFullPull = true)
        loading = false
    }
    HorizontalDivider(thickness = 1.dp, color = tokens.rule)
    Text(
        uiString("file.apkMetadata"),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = tokens.ink
    )
    val info = apk
    when {
        loading -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = tokens.accent, trackColor = tokens.rule)
        info == null -> Text(uiString("file.apkMetadataUnavailable"), color = tokens.muted, fontSize = 12.sp)
        else -> {
            DetailField(uiString("file.apkLabel"), info.label.orEmpty())
            DetailField(uiString("app.packageName"), info.packageName)
            val version = listOfNotNull(info.versionName, info.versionCode?.toString()).joinToString(" · ")
            DetailField(uiString("file.apkVersion"), version)
            DetailField(uiString("app.sdkRange"), "${info.minSdk ?: "—"} / ${info.targetSdk ?: "—"}")
        }
    }
}

@Composable
private fun SuModeBanner(suLabel: String, onExitSu: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.statusWarnSoft)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = tokens.statusWarn,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = uiString("file.root.banner", suLabel),
                fontSize = 12.sp,
                color = tokens.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = uiString("file.root.exitSu"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onExitSu)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
    }
}

@Composable
private fun FileEmptyState(state: FileUiState, onEvent: (FileUiEvent) -> Unit, onUpload: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    if (state.listingError != null && state.isPermissionDenied) {
        PermissionDeniedState(state, onEvent)
        return
    }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.FolderOpen, null, tint = tokens.muted, modifier = Modifier.size(32.dp))
            Text(
                when {
                    state.listingError != null -> uiString("file.list.errorTitle")
                    state.filterStr.isNotEmpty() -> uiString("file.noMatches")
                    else -> uiString("file.empty.title")
                },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink
            )
            when {
                state.listingError != null -> {
                    Text(state.listingError, color = tokens.muted, fontSize = 12.sp)
                    TextButton(onClick = { onEvent(FileUiEvent.Navigation.Refresh) }) { Text(uiString("file.refresh")) }
                }
                state.filterStr.isNotEmpty() -> {
                    TextButton(onClick = { onEvent(FileUiEvent.UI.UpdateFilter("")) }) { Text(uiString("file.clearSearch")) }
                }
                else -> {
                    Text(uiString("file.dropHint"), color = tokens.muted, fontSize = 12.sp)
                    val shape = RoundedCornerShape(tokens.controlRadius)
                    Surface(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(shape)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(onClick = onUpload),
                        shape = shape,
                        color = tokens.controlFill,
                        contentColor = tokens.ink,
                        border = BorderStroke(1.dp, tokens.rule)
                    ) {
                        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            Text(uiString("file.upload"), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionDeniedState(state: FileUiState, onEvent: (FileUiEvent) -> Unit) {
    val tokens = LocalDesktopTokens.current
    val status = state.privilegeStatus
    val canRestart = status?.canRestartAdbRoot == true
    val canUseSu = status?.canUseSu == true
    val diagParts = buildList {
        if (status?.debuggable == true) add(uiString("file.root.diag.debuggable"))
        val suFlavor = status?.suFlavor
        val suPath = status?.suPath
        if (suPath != null && suFlavor != null) {
            add(uiString("file.root.diag.su", suPath, suFlavor.displayName))
        } else if (suPath != null) {
            add(uiString("file.root.diag.suFoundUnsupported", suPath))
        }
        status?.uid?.let { add(uiString("file.root.diag.uid", it.toString())) }
    }
    val diagText = if (diagParts.isNotEmpty()) {
        diagParts.joinToString(" · ")
    } else if (status != null) {
        uiString("file.root.diag.noMethod")
    } else {
        null
    }
    val hintText = when {
        canRestart && canUseSu -> uiString("file.root.hintBoth")
        canRestart -> uiString("file.root.hintAdbRoot")
        canUseSu -> uiString("file.root.hintSuOnly")
        status != null -> uiString("file.root.hintUnavailable")
        else -> null
    }
    val shape = RoundedCornerShape(tokens.controlRadius)

    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(50),
                color = tokens.panel,
                border = BorderStroke(1.dp, tokens.rule)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = tokens.statusWarn,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = uiString("file.root.deniedTitle", state.parentPath),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink,
                textAlign = TextAlign.Center
            )
            Text(
                text = state.listingError.orEmpty(),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = tokens.muted,
                textAlign = TextAlign.Center
            )
            if (diagText != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = tokens.panel,
                    border = BorderStroke(1.dp, tokens.rule)
                ) {
                    Text(
                        text = diagText,
                        fontSize = 11.5.sp,
                        color = tokens.muted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canRestart) {
                    Surface(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(shape)
                            .then(
                                if (!state.isSwitchingPrivilege) {
                                    Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onEvent(FileUiEvent.Privilege.RestartAdbRoot) }
                                } else Modifier
                            ),
                        shape = shape,
                        color = if (state.isSwitchingPrivilege) tokens.accent.copy(alpha = 0.65f) else tokens.accent,
                        contentColor = tokens.onAccent
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (state.isSwitchingPrivilege) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 1.6.dp,
                                    color = tokens.onAccent
                                )
                            }
                            Text(
                                text = uiString(
                                    if (state.isSwitchingPrivilege) "file.root.restartingAdb"
                                    else "file.root.restartAdb"
                                ),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (canUseSu) {
                    val isPrimary = !canRestart
                    Surface(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(shape)
                            .then(
                                if (!state.isSwitchingPrivilege) {
                                    Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onEvent(FileUiEvent.Privilege.EnableSuMode) }
                                } else Modifier
                            ),
                        shape = shape,
                        color = if (isPrimary) tokens.accent else tokens.controlFill,
                        contentColor = if (isPrimary) tokens.onAccent else tokens.ink,
                        border = if (isPrimary) null else BorderStroke(1.dp, tokens.rule)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = uiString("file.root.useSuTemp"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
                TextButton(
                    onClick = { onEvent(FileUiEvent.Navigation.Refresh) },
                    enabled = !state.isSwitchingPrivilege
                ) {
                    Text(uiString("file.refresh"), fontSize = 12.sp)
                }
            }
            if (hintText != null) {
                Text(
                    text = hintText,
                    fontSize = 11.5.sp,
                    color = tokens.muted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun rememberFileDropTarget(
    viewModel: FileViewModel, uiState: FileUiState, onApkDrop: (ApkActionRequest) -> Unit
): DragAndDropTarget {
    val directory by rememberUpdatedState(uiState)
    val requestApkAction by rememberUpdatedState(onApkDrop)
    return remember(viewModel) {
        object : DragAndDropTarget {
            private var source: FileUiState? = null
            override fun onStarted(event: DragAndDropEvent) {
                source = directory
                viewModel.onEvent(FileUiEvent.Drag.StartDrag)
            }

            override fun onEnded(event: DragAndDropEvent) {
                source = null
                viewModel.onEvent(FileUiEvent.Drag.DragEnd)
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val origin = source ?: return false
                val device = origin.device ?: return false
                val files = extractFilesFromEvent(event)
                if (files.isEmpty()) return false
                val upload: (List<String>) -> Unit = { paths ->
                    viewModel.onFileOperation(FileUiEvent.FileOperation.UploadFiles(paths), origin)
                }
                val request = ApkActionRequest(device, files, uploadDirectory = origin.parentPath, upload = upload)
                if (request.apkFiles.isEmpty()) upload(files) else requestApkAction(request)
                return true
            }
        }
    }
}

internal fun parentDirectory(path: String) = path.trimEnd('/').substringBeforeLast('/').ifEmpty { "/" }
