package me.newbieeming.screen.file

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.newbieeming.component.uiString
import me.newbieeming.component.WorkspaceSearch
import me.newbieeming.ddmlib.DeviceFileEntry

internal sealed interface FilePrompt {
    val directory: FileUiState

    data class Name(
        override val directory: FileUiState,
        val entry: DeviceFileEntry? = null,
        val folder: Boolean = false
    ) : FilePrompt

    data class Delete(override val directory: FileUiState, val entries: List<DeviceFileEntry>) : FilePrompt
}

@Composable
internal fun FileHeader(
    state: FileUiState,
    wide: Boolean,
    expandedToolbar: Boolean,
    editingPath: Boolean,
    onEditPath: (Boolean) -> Unit,
    onPathFocus: (Boolean) -> Unit,
    searchFocus: FocusRequester,
    searchValue: TextFieldValue,
    onSearchChange: (TextFieldValue) -> Unit,
    onSearchFocus: (Boolean) -> Unit,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FileIconButton(
                icon = Icons.Default.ArrowUpward,
                label = uiString("file.back"),
                onClick = { onEvent(FileUiEvent.Navigation.NavigateToPath(parentDirectory(state.parentPath))) },
                enabled = state.parentPath != "/"
            )
            DirectoryPathBar(
                state.parentPath, editingPath, onEditPath, onPathFocus, Modifier.weight(1f),
                onCopy = { onEvent(FileUiEvent.UI.CopyPath(state.parentPath)) },
                onJump = { onEvent(FileUiEvent.Navigation.JumpToClipboardPath) },
                onNavigate = { onEvent(FileUiEvent.Navigation.OpenPath(it)) }
            )
            if (wide) {
                SearchField(searchValue, searchFocus, onSearchFocus, onSearchChange, Modifier.width(232.dp))
            }
        }
        if (!wide) SearchField(searchValue, searchFocus, onSearchFocus, onSearchChange, Modifier.fillMaxWidth())
        if (state.isSelectionMode) {
            SelectionToolbar(state, expandedToolbar, onEvent, onOperation, onPrompt)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val uploadLabel = uiString("file.upload")
                FileTooltip(uploadLabel) {
                    FilledTonalButton(onClick = { onOperation(FileUiEvent.FileOperation.Imported) }) {
                        Icon(Icons.Outlined.Upload, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(uploadLabel)
                    }
                }
                NewFileMenu(state, onPrompt)
                VerticalDivider(Modifier.height(24.dp).padding(horizontal = 4.dp))
                FileIconButton(
                    Icons.Default.Refresh, uiString("file.refresh"),
                    onClick = { onEvent(FileUiEvent.Navigation.Refresh) }
                )
                FavoritesMenu(state, onEvent)
                Spacer(Modifier.weight(1f))
                DirectoryActions(state, expandedToolbar, onEvent, onPrompt)
            }
        }
    }
}

@Composable
private fun DirectoryPathBar(
    path: String,
    editing: Boolean,
    onEdit: (Boolean) -> Unit,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier,
    onCopy: () -> Unit,
    onJump: () -> Unit,
    onNavigate: (String) -> Unit
) {
    var input by remember(path, editing) { mutableStateOf(path) }
    val requester = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val invalidPath = editing && !input.startsWith('/')
    val pathStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    val borderColor = when {
        invalidPath -> colors.error
        editing -> colors.primary
        else -> colors.outlineVariant
    }
    val navigate = {
        if (!invalidPath) {
            onNavigate(input)
            onEdit(false)
        }
    }
    Surface(
        modifier = modifier, shape = CircleShape,
        color = colors.surfaceContainerLow, border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            Modifier.heightIn(min = TextFieldDefaults.MinHeight).padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileIconButton(Icons.Outlined.ContentCopy, uiString("file.copyDirectoryPath"), onClick = onCopy)
            FileIconButton(Icons.Outlined.ContentPaste, uiString("file.jumpToClipboard"), onClick = onJump)
            VerticalDivider(Modifier.height(24.dp))
            if (editing) {
                val pathLabel = uiString("file.path")
                LaunchedEffect(Unit) { requester.requestFocus() }
                DisposableEffect(Unit) { onDispose { onFocus(false) } }
                TextField(
                    value = input, onValueChange = { input = it },
                    modifier = Modifier.weight(1f).focusRequester(requester).onFocusChanged { onFocus(it.isFocused) }
                        .onPreviewKeyEvent {
                            when {
                                it.type != KeyEventType.KeyDown -> false
                                it.key == Key.Enter -> { navigate(); true }
                                it.key == Key.Escape -> { onEdit(false); true }
                                else -> false
                            }
                        }.semantics { contentDescription = pathLabel },
                    textStyle = pathStyle, singleLine = true, isError = invalidPath,
                    placeholder = { Text(pathLabel) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        errorContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navigate() })
                )
            } else {
                val editLabel = uiString("file.editPath")
                FileTooltip(editLabel, Modifier.weight(1f)) {
                    TextButton(
                        onClick = { onEdit(true) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = TextFieldDefaults.MinHeight),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        Text(path, Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = pathStyle)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    value: TextFieldValue,
    focus: FocusRequester,
    onFocus: (Boolean) -> Unit,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier
) {
    val label = uiString("file.search")
    FileTooltip(label, modifier) {
        WorkspaceSearch(
            value = value, onValueChange = onChange, placeholder = label,
            modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { onFocus(it.isFocused) }
        )
    }
}

@Composable
private fun NewFileMenu(state: FileUiState, onPrompt: (FilePrompt) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FileIconButton(Icons.Default.Add, uiString("file.new"), onClick = { expanded = true })
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(uiString("file.newFolder")) },
                onClick = { expanded = false; onPrompt(FilePrompt.Name(state, folder = true)) }
            )
            DropdownMenuItem(
                text = { Text(uiString("file.newFile")) },
                onClick = { expanded = false; onPrompt(FilePrompt.Name(state)) }
            )
        }
    }
}

@Composable
private fun FavoritesMenu(state: FileUiState, onEvent: (FileUiEvent) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FileIconButton(Icons.Default.StarBorder, uiString("favorites.title"), onClick = {
            onEvent(FileUiEvent.Favorites.RefreshFavorites)
            expanded = true
        })
        DropdownMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(max = 360.dp)) {
            if (state.favorites.isEmpty()) {
                DropdownMenuItem(text = { Text(uiString("favorites.empty")) }, enabled = false, onClick = {})
            }
            for (path in state.favorites) {
                DropdownMenuItem(
                    text = { Text(path, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        FileIconButton(Icons.Default.Close, uiString("favorites.cancel"), onClick = {
                            onEvent(FileUiEvent.Favorites.ToggleFavorite(path))
                        })
                    },
                    onClick = {
                        expanded = false
                        onEvent(FileUiEvent.Navigation.NavigateToFavorite(path))
                    }
                )
            }
        }
    }
}

@Composable
private fun DirectoryActions(
    state: FileUiState,
    expanded: Boolean,
    onEvent: (FileUiEvent) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    FileToolbarActions(
        expanded,
        listOf(
            FileToolbarAction(uiString("file.selection.mode"), Icons.Outlined.SelectAll) {
                onEvent(FileUiEvent.UI.ToggleSelectionMode)
            },
            FileToolbarAction(
                uiString(if (state.filterStr.isBlank()) "file.deleteVisible" else "file.deleteFiltered"),
                Icons.Outlined.DeleteOutline, enabled = state.children.isNotEmpty() && !state.isLoading,
                destructive = true, buttonLabel = uiString("file.delete")
            ) { onPrompt(FilePrompt.Delete(state, state.children)) }
        )
    )
}

@Composable
private fun SelectionToolbar(
    state: FileUiState,
    expanded: Boolean,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    val files = state.children.filter { it.absolutePath in state.selectedFilePaths }
    val allFavorites = files.isNotEmpty() && files.all { it.absolutePath in state.favorites }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FileIconButton(Icons.Default.Close, uiString("file.selection.cancel"), onClick = {
            onEvent(FileUiEvent.UI.ToggleSelectionMode)
        })
        Text(
            uiString("file.selection.count", files.size), modifier = Modifier.weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        val selectAll = uiString("file.selectAll")
        FileTooltip(selectAll) {
            TextButton(onClick = { onEvent(FileUiEvent.UI.SelectAllFiles) }) { Text(selectAll) }
        }
        FileToolbarActions(
            expanded,
            listOf(
                FileToolbarAction(uiString("file.download"), Icons.Outlined.Download, enabled = files.isNotEmpty()) {
                    onOperation(FileUiEvent.FileOperation.DownloadFiles(files))
                },
                FileToolbarAction(
                    uiString(if (allFavorites) "favorites.cancel" else "favorites.add"),
                    Icons.Default.StarBorder, enabled = files.isNotEmpty()
                ) {
                    onEvent(FileUiEvent.Favorites.SetFavorites(files.map { it.absolutePath }.toSet(), !allFavorites))
                },
                FileToolbarAction(
                    uiString("file.delete"), Icons.Outlined.DeleteOutline,
                    enabled = files.isNotEmpty(), destructive = true, buttonLabel = null
                ) { onPrompt(FilePrompt.Delete(state, files)) }
            )
        )
    }
}

private data class FileToolbarAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val buttonLabel: String? = label,
    val onClick: () -> Unit
)

@Composable
private fun FileToolbarActions(expanded: Boolean, actions: List<FileToolbarAction>) {
    val colors = MaterialTheme.colorScheme
    if (expanded) {
        actions.forEach { action ->
            val contentColor = if (action.destructive) colors.error else colors.onSurfaceVariant
            FileTooltip(action.label) {
                if (action.buttonLabel == null) {
                    IconButton(
                        onClick = action.onClick, enabled = action.enabled,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = contentColor)
                    ) { Icon(action.icon, action.label) }
                } else {
                    TextButton(
                        onClick = action.onClick, enabled = action.enabled,
                        colors = ButtonDefaults.textButtonColors(contentColor = contentColor)
                    ) {
                        Icon(action.icon, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(action.buttonLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    } else {
        var open by remember { mutableStateOf(false) }
        Box {
            FileIconButton(
                Icons.Default.MoreVert, uiString("action.more"),
                enabled = actions.any { it.enabled }, onClick = { open = true }
            )
            DropdownMenu(open, onDismissRequest = { open = false }) {
                actions.forEach { action ->
                    if (action.destructive) HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        leadingIcon = { Icon(action.icon, null) },
                        enabled = action.enabled,
                        colors = if (action.destructive) MenuDefaults.itemColors(
                            textColor = colors.error, leadingIconColor = colors.error
                        ) else MenuDefaults.itemColors(),
                        onClick = { open = false; action.onClick() }
                    )
                }
            }
        }
    }
}

@Composable
private fun FileIconButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    FileTooltip(label) {
        IconButton(onClick = onClick, enabled = enabled) { Icon(icon, label) }
    }
}

@Composable
internal fun FilePromptDialog(
    prompt: FilePrompt,
    onDismiss: () -> Unit,
    onConfirm: (FileUiEvent.FileOperation) -> Unit
) {
    when (prompt) {
        is FilePrompt.Name -> {
            var name by remember(prompt) { mutableStateOf(prompt.entry?.name.orEmpty()) }
            val focus = remember { FocusRequester() }
            val valid = name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\u0000' !in name
            val title = when {
                prompt.entry != null -> uiString("file.rename")
                prompt.folder -> uiString("file.newFolder")
                else -> uiString("file.newFile")
            }
            val submit = {
                if (valid) onConfirm(
                    when {
                        prompt.entry != null -> FileUiEvent.FileOperation.RenameFile(prompt.entry.absolutePath, name)
                        prompt.folder -> FileUiEvent.FileOperation.CreateFolder(name)
                        else -> FileUiEvent.FileOperation.CreateFile(name)
                    }
                )
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(title) },
                text = {
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) { submit(); true }
                            else false
                        },
                        isError = name.isNotEmpty() && !valid,
                        label = { Text(uiString("file.column.name")) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() })
                    )
                },
                confirmButton = { TextButton(onClick = submit, enabled = valid) { Text(uiString("button.confirm")) } },
                dismissButton = { TextButton(onClick = onDismiss) { Text(uiString("button.cancel")) } }
            )
        }
        is FilePrompt.Delete -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(uiString("file.confirmDelete", prompt.entries.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(prompt.directory.device?.serialNumber.orEmpty() + " · " + prompt.directory.parentPath)
                    if (prompt.entries.size == 1) Text(prompt.entries.single().name)
                    Text(uiString("file.deletePermanent"))
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(FileUiEvent.FileOperation.DeleteFiles(prompt.entries)) }) {
                    Text(uiString("file.delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(uiString("button.cancel")) } }
        )
    }
}
