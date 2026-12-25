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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed as isControlHeld
import androidx.compose.ui.input.pointer.isMetaPressed as isCommandHeld
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import org.jetbrains.skiko.hostOs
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
private val SIDEBAR_EXPANDED_WIDTH = 162.dp
private val SIDEBAR_COLLAPSED_WIDTH = 48.dp
private val SIDEBAR_BREAKPOINT = 760.dp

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
    val areaFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    var editingPath by remember(state.parentPath) { mutableStateOf(false) }
    var pathFocused by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var searchInput by remember(state.parentPath) { mutableStateOf(TextFieldValue()) }
    var prompt by remember { mutableStateOf<FilePrompt?>(null) }
    var inspectedPath by remember(state.parentPath) { mutableStateOf<String?>(null) }
    var sortState by remember { mutableStateOf(FileSortState()) }
    var sidebarExpanded by remember {
        mutableStateOf(PreferencesUtil.get(PreferencesUtil.PREFERENCES_FILE_SIDEBAR_EXPANDED, true))
    }
    val inspected = state.children.firstOrNull { it.absolutePath == inspectedPath }
    val sortedChildren = remember(state.children, sortState) { sortFileEntries(state.children, sortState) }
    val previewSiblings = remember(sortedChildren) { sortedChildren.filterNot { it.isDirectory } }
    val openPreview: (DeviceFileEntry) -> Unit = { target ->
        if (!target.isDirectory) {
            FilePreviewManager.open(device, target, previewSiblings, state.activeSuFlavor)
        }
    }
    val searchValue = searchInput.takeIf { it.text == state.filterStr }
        ?: TextFieldValue(state.filterStr, TextRange(state.filterStr.length))
    val windowInfo = LocalWindowInfo.current
    val modifierHeld = windowInfo.isWindowFocused &&
        if (hostOs.isMacOS) windowInfo.keyboardModifiers.isCommandHeld else windowInfo.keyboardModifiers.isControlHeld
    val showShortcuts by produceState(false, modifierHeld) {
        value = false
        if (modifierHeld) {
            delay(400)
            value = true
        }
    }

    val previewKey by rememberUpdatedState<(KeyEvent) -> Boolean>({ event ->
        if (event.type != KeyEventType.KeyDown) false
        else {
            val shortcut = event.hasFileShortcutModifier()
            when {
                !state.isSelectionMode && shortcut && event.key == Key.L -> { editingPath = true; true }
                !state.isSelectionMode && shortcut && event.key == Key.F -> { searchFocus.requestFocus(); true }
                event.key == Key.F5 || shortcut && event.key == Key.R -> {
                    viewModel.onEvent(FileUiEvent.Navigation.Refresh)
                    true
                }
                shortcut && event.key == Key.C && searchFocused && searchValue.selection.collapsed -> {
                    viewModel.onEvent(FileUiEvent.UI.CopyPath(state.parentPath))
                    true
                }
                event.key == Key.Escape && state.isSelectionMode && !pathFocused -> {
                    viewModel.onEvent(FileUiEvent.UI.ToggleSelectionMode)
                    true
                }
                event.key == Key.Escape && searchFocused -> {
                    viewModel.onEvent(FileUiEvent.UI.UpdateFilter(""))
                    areaFocus.requestFocus()
                    true
                }
                pathFocused || searchFocused -> false
                shortcut && event.key == Key.A -> { viewModel.onEvent(FileUiEvent.UI.SelectAllFiles); true }
                shortcut && event.key == Key.V -> {
                    viewModel.onEvent(FileUiEvent.Navigation.JumpToClipboardPath)
                    true
                }
                event.key == Key.Escape && inspectedPath != null -> { inspectedPath = null; true }
                event.key == Key.Spacebar &&
                    !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed && !event.isShiftPressed &&
                    inspected != null && !inspected.isDirectory -> {
                    openPreview(inspected)
                    true
                }
                event.key == Key.Escape || event.key == Key.Backspace -> {
                    if (state.filterStr.isNotEmpty()) {
                        val query = if (event.key == Key.Backspace) state.filterStr.dropLast(1) else ""
                        viewModel.onEvent(FileUiEvent.UI.UpdateFilter(query))
                    } else {
                        viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath(parentDirectory(state.parentPath)))
                    }
                    true
                }
                !state.isSelectionMode && !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed &&
                    (event.key.keyCode in Key.A.keyCode..Key.Z.keyCode ||
                        event.key.keyCode in Key.Zero.keyCode..Key.Nine.keyCode) -> {
                    viewModel.onEvent(FileUiEvent.UI.UpdateFilter(state.filterStr + Char(event.key.nativeKeyCode).lowercase()))
                    searchFocus.requestFocus()
                    true
                }
                else -> false
            }
        }
    })
    val unhandledKey by rememberUpdatedState<(KeyEvent) -> Boolean>({ event ->
        if (event.type == KeyEventType.KeyDown && event.hasFileShortcutModifier() && event.key == Key.C &&
            !pathFocused && !searchFocused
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

    LaunchedEffect(state.isSelectionMode) {
        // The toolbar replaces the focused entry and exit buttons when selection mode changes.
        areaFocus.requestFocus()
    }
    LaunchedEffect(state.parentPath) {
        listState.scrollToItem(0)
        if (!editingPath && !searchFocused) {
            areaFocus.requestFocus()
        }
    }
    LaunchedEffect(inspectedPath, editingPath, searchFocused) {
        if (inspectedPath != null && !editingPath && !searchFocused) {
            areaFocus.requestFocus()
        }
    }
    LaunchedEffect(taskPaneOpen) {
        if (taskPaneOpen) inspectedPath = null
    }
    LaunchedEffect(state.toast) {
        if (state.toast.isNotEmpty()) {
            snackbar.showSnackbar(state.toast)
            // A newer message may have arrived while the snackbar was visible.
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
        val showSidebar = availableWidth >= SIDEBAR_BREAKPOINT
        val sidebarCollapsed = showSidebar && !sidebarExpanded
        val sidebarWidth = if (sidebarCollapsed) SIDEBAR_COLLAPSED_WIDTH else SIDEBAR_EXPANDED_WIDTH
        val dockDetails = availableWidth >= 960.dp && !taskPaneOpen
        val detailsWidth = 296.dp
        val showDetails = dockDetails && inspected != null
        val tableWidth = availableWidth -
            (if (showSidebar) sidebarWidth + 1.dp else 0.dp) -
            (if (showDetails) detailsWidth + 1.dp else 0.dp)
        val showDetailsColumns = tableWidth >= 460.dp
        val showPermissions = tableWidth >= 620.dp
        val showQuickActions = tableWidth >= 680.dp

        val details: @Composable (DeviceFileEntry) -> Unit = { entry ->
            FileInspector(
                entry = entry,
                device = device,
                suFlavor = state.activeSuFlavor,
                onClose = { inspectedPath = null },
                onDownload = {
                    viewModel.onFileOperation(FileUiEvent.FileOperation.DownloadFiles(listOf(entry)), state)
                },
                onCopy = { viewModel.onEvent(FileUiEvent.UI.CopyPath(entry.absolutePath)) }
            )
        }

        Column(Modifier.fillMaxSize()) {
            FileHeader(
                state = state,
                wide = availableWidth >= 660.dp,
                expandedToolbar = availableWidth >= 900.dp,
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
                onEvent = viewModel::onEvent,
                onOperation = { viewModel.onFileOperation(it, state) },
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
                    } else {
                        FileColumnLabels(
                            showDetailsColumns = showDetailsColumns,
                            showPermissions = showPermissions,
                            showQuickActions = showQuickActions,
                            selecting = state.isSelectionMode,
                            sort = sortState,
                            onSortChange = { clicked ->
                                sortState = if (sortState.column == clicked) {
                                    sortState.copy(ascending = !sortState.ascending)
                                } else {
                                    FileSortState(clicked, ascending = clicked == FileSortColumn.Name)
                                }
                            }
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
                                        inspected = showDetails && entry.absolutePath == inspectedPath,
                                        favorite = entry.absolutePath in state.favorites,
                                        onEvent = viewModel::onEvent,
                                        onOperation = { viewModel.onFileOperation(it, state) },
                                        onInspect = {
                                            if (taskPaneOpen) onCloseTaskPane()
                                            inspectedPath = entry.absolutePath
                                        },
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
                        modifier = Modifier.width(detailsWidth).fillMaxHeight(),
                        color = tokens.panel
                    ) {
                        details(inspected)
                    }
                }
            }
        }

        if (!dockDetails && !taskPaneOpen && inspected != null) {
            Dialog(onDismissRequest = { inspectedPath = null }) {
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
        if (modifierHeld && showShortcuts && prompt == null && (dockDetails || inspected == null)) {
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
