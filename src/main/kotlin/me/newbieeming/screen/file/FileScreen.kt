package me.newbieeming.screen.file

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.isCtrlPressed as isControlHeld
import androidx.compose.ui.input.pointer.isMetaPressed as isCommandHeld
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ddmlib.IDevice
import kotlinx.coroutines.delay
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DetailField
import me.newbieeming.component.PaneHeader
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ApkMetadata
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DeviceFileMetadata
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.readApkMetadata
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.screen.tasks.ApkActionRequest
import org.jetbrains.skiko.hostOs

internal data class FilePathRequest(val device: IDevice, val path: String)

@Composable
internal fun FileScreen(
    pathRequest: FilePathRequest?,
    onPathHandled: (FilePathRequest) -> Unit,
    keyboard: FileKeyboard,
    onApkDrop: (ApkActionRequest) -> Unit,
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
            viewModel.openPath(request.path, request.device)
            onPathHandled(request)
        }
    }
    if (target == null || state.device !== target) EmptyScreen()
    else key(target) { FileBrowser(viewModel, state, target, keyboard, onApkDrop) }
}

@Composable
private fun FileBrowser(
    viewModel: FileViewModel,
    state: FileUiState,
    device: IDevice,
    keyboard: FileKeyboard,
    onApkDrop: (ApkActionRequest) -> Unit
) {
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
    val inspected = state.children.firstOrNull { it.absolutePath == inspectedPath }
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
                shortcut && event.key == Key.L -> { editingPath = true; true }
                shortcut && event.key == Key.F -> { searchFocus.requestFocus(); true }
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
                event.key == Key.Escape || event.key == Key.Backspace -> {
                    if (state.filterStr.isNotEmpty()) {
                        val query = if (event.key == Key.Backspace) state.filterStr.dropLast(1) else ""
                        viewModel.onEvent(FileUiEvent.UI.UpdateFilter(query))
                    } else {
                        viewModel.onEvent(FileUiEvent.Navigation.NavigateToPath(parentDirectory(state.parentPath)))
                    }
                    true
                }
                !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed &&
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

    LaunchedEffect(state.isSelectionMode) {
        // The toolbar replaces the focused entry and exit buttons when selection mode changes.
        areaFocus.requestFocus()
    }
    LaunchedEffect(state.parentPath) { listState.scrollToItem(0) }
    LaunchedEffect(state.toast) {
        if (state.toast.isNotEmpty()) {
            snackbar.showSnackbar(state.toast)
            // A newer message may have arrived while the snackbar was visible.
            if (viewModel.uiState.value.toast == state.toast) viewModel.onEvent(FileUiEvent.UI.Toast(""))
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .dragAndDropTarget(::acceptsFileDrop, rememberFileDropTarget(viewModel, state, onApkDrop))
            .focusRequester(areaFocus)
            .focusable()
    ) {
        val availableWidth = maxWidth
        val dockDetails = availableWidth >= 960.dp
        val detailsWidth = 296.dp
        val details: @Composable (DeviceFileEntry) -> Unit = { entry ->
            FileInspector(
                entry = entry,
                device = device,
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
                onPrompt = { prompt = it }
            )
            Box(Modifier.fillMaxWidth().height(4.dp), contentAlignment = Alignment.BottomCenter) {
                if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider()
            }
            val showDetails = dockDetails && inspected != null
            val wide = availableWidth - (if (showDetails) detailsWidth else 0.dp) >= 660.dp
            Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (state.children.isEmpty()) {
                        if (!state.isLoading) {
                            FileEmptyState(state, viewModel::onEvent, onUpload = {
                                viewModel.onFileOperation(FileUiEvent.FileOperation.Imported, state)
                            })
                        }
                    } else {
                        FileColumnLabels(wide, state.isSelectionMode)
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 10.dp)) {
                                items(state.children, key = { it.absolutePath }) { entry ->
                                    FileContent(
                                        file = entry,
                                        wide = wide,
                                        selecting = state.isSelectionMode,
                                        selected = entry.absolutePath in state.selectedFilePaths,
                                        inspected = showDetails && entry.absolutePath == inspectedPath,
                                        favorite = entry.absolutePath in state.favorites,
                                        onEvent = viewModel::onEvent,
                                        onOperation = { viewModel.onFileOperation(it, state) },
                                        onInspect = { inspectedPath = entry.absolutePath },
                                        onRename = { prompt = FilePrompt.Name(state, entry) },
                                        onDelete = { prompt = FilePrompt.Delete(state, listOf(entry)) }
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                                }
                            }
                            VerticalScrollbar(
                                adapter = rememberScrollbarAdapter(listState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp, horizontal = 3.dp)
                            )
                        }
                    }
                }
                if (dockDetails && inspected != null) {
                    VerticalDivider()
                    Surface(
                        Modifier.width(detailsWidth).fillMaxHeight(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) { details(inspected) }
                }
            }
        }
        if (!dockDetails && inspected != null) {
            Dialog(onDismissRequest = { inspectedPath = null }) {
                Surface(
                    Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(max = 560.dp),
                    shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) { details(inspected) }
            }
        }
        if (modifierHeld && showShortcuts && prompt == null && (dockDetails || inspected == null)) {
            FileShortcutGuide(Modifier.align(Alignment.BottomEnd).padding(16.dp).heightIn(max = maxHeight * 0.7f))
        }
        if (state.isDragging) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.UploadFile, null)
                    Text(state.uploadTipText, style = MaterialTheme.typography.titleSmall)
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
private fun FileInspector(
    entry: DeviceFileEntry, device: IDevice, onClose: () -> Unit, onDownload: () -> Unit, onCopy: () -> Unit
) {
    val metadata = key(entry.absolutePath) {
        val result by produceState<DeviceFileMetadata?>(null, entry) {
            value = DeviceOperate.fileMetadata(device, entry.absolutePath)
        }
        result
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        PaneHeader(entry.name, onClose)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onDownload) {
                Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(uiString("file.download"))
            }
            TextButton(onClick = onCopy) { Text(uiString("file.copyPath")) }
        }
        HorizontalDivider()
        val scrollState = rememberScrollState()
        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scrollState).padding(top = 8.dp, bottom = 8.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                DetailField(uiString("file.path"), entry.absolutePath)
                DetailField(uiString("file.type"), uiString(fileKindKey(entry.type)))
                if (!entry.isDirectory) {
                    val size = metadata?.size ?: entry.size.toLongOrNull()
                    DetailField(uiString("file.column.size"), size?.let { "${fileSize(it)} · ${uiString("file.bytes", it)}" }.orEmpty())
                }
                if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                    key(entry.absolutePath) { ApkDetails(entry, device) }
                }
                HorizontalDivider()
                Text(uiString("file.metadata"), style = MaterialTheme.typography.titleSmall)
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
    var loading by remember(entry) { mutableStateOf(true) }
    val apk by produceState<ApkMetadata?>(null, entry) {
        value = readApkMetadata(device, entry.absolutePath, allowFullPull = true)
        loading = false
    }
    HorizontalDivider()
    Text(uiString("file.apkMetadata"), style = MaterialTheme.typography.titleSmall)
    val info = apk
    when {
        loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        info == null -> Text(uiString("file.apkMetadataUnavailable"), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun FileEmptyState(state: FileUiState, onEvent: (FileUiEvent) -> Unit, onUpload: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.FolderOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
            Text(
                when {
                    state.listingError != null -> uiString("file.list.errorTitle")
                    state.filterStr.isNotEmpty() -> uiString("file.noMatches")
                    else -> uiString("file.empty.title")
                },
                style = MaterialTheme.typography.titleMedium
            )
            when {
                state.listingError != null -> {
                    Text(state.listingError, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { onEvent(FileUiEvent.Navigation.Refresh) }) { Text(uiString("file.refresh")) }
                }
                state.filterStr.isNotEmpty() -> {
                    TextButton(onClick = { onEvent(FileUiEvent.UI.UpdateFilter("")) }) { Text(uiString("file.clearSearch")) }
                }
                else -> {
                    Text(uiString("file.dropHint"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(onClick = onUpload) { Text(uiString("file.upload")) }
                }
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
