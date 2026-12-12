package me.newbieeming.screen.file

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
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.newbieeming.component.uiString
import me.newbieeming.component.WorkspaceSearch
import me.newbieeming.ddmlib.ClipboardUtil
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
    editingPath: Boolean,
    onEditPath: (Boolean) -> Unit,
    onPathFocus: (Boolean) -> Unit,
    searchFocus: FocusRequester,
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
            IconButton(
                onClick = { onEvent(FileUiEvent.Navigation.NavigateToPath(parentDirectory(state.parentPath))) },
                enabled = state.parentPath != "/"
            ) { Icon(Icons.Default.ArrowUpward, uiString("file.back")) }
            PathField(state.parentPath, editingPath, onEditPath, onPathFocus, Modifier.weight(1f)) {
                onEvent(FileUiEvent.Navigation.OpenPath(it))
            }
            if (wide) {
                SearchField(state.filterStr, searchFocus, onSearchFocus, onEvent, Modifier.width(232.dp))
            }
        }
        if (!wide) SearchField(state.filterStr, searchFocus, onSearchFocus, onEvent, Modifier.fillMaxWidth())
        if (state.isSelectionMode) {
            SelectionToolbar(state, onEvent, onOperation, onPrompt)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(onClick = { onOperation(FileUiEvent.FileOperation.Imported) }) {
                    Icon(Icons.Outlined.Upload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(uiString("file.upload"))
                }
                NewFileMenu(state, onPrompt)
                IconButton(onClick = { onEvent(FileUiEvent.Navigation.Refresh) }) {
                    Icon(Icons.Default.Refresh, uiString("file.refresh"))
                }
                FavoritesMenu(state, onEvent)
                Spacer(Modifier.weight(1f))
                DirectoryMenu(state, onEvent, onPrompt)
            }
        }
    }
}

@Composable
private fun PathField(
    path: String,
    editing: Boolean,
    onEdit: (Boolean) -> Unit,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier,
    onNavigate: (String) -> Unit
) {
    val pathLabel = uiString("file.path")
    var input by remember(path, editing) { mutableStateOf(path) }
    val requester = remember { FocusRequester() }
    val navigate = {
        if (input.startsWith('/')) {
            onNavigate(input)
            onEdit(false)
        }
    }
    if (editing) {
        LaunchedEffect(Unit) { requester.requestFocus() }
        DisposableEffect(Unit) { onDispose { onFocus(false) } }
        OutlinedTextField(
            value = input, onValueChange = { input = it },
            modifier = modifier.focusRequester(requester).onFocusChanged { onFocus(it.isFocused) }
                .onPreviewKeyEvent {
                    when {
                        it.type != KeyEventType.KeyDown -> false
                        it.key == Key.Enter -> { navigate(); true }
                        it.key == Key.Escape -> { onEdit(false); true }
                        else -> false
                    }
                },
            shape = CircleShape,
            placeholder = { Text(pathLabel) },
            singleLine = true,
            isError = !input.startsWith('/'),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { navigate() })
        )
    } else {
        OutlinedButton(
            onClick = { onEdit(true) },
            modifier = modifier.heightIn(min = TextFieldDefaults.MinHeight).semantics { contentDescription = pathLabel }
        ) {
            Text(
                path, modifier = Modifier.fillMaxWidth(), maxLines = 1,
                overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    focus: FocusRequester,
    onFocus: (Boolean) -> Unit,
    onEvent: (FileUiEvent) -> Unit,
    modifier: Modifier
) {
    WorkspaceSearch(
        query = query,
        onQueryChange = { onEvent(FileUiEvent.UI.UpdateFilter(it)) },
        modifier = modifier.focusRequester(focus).onFocusChanged { onFocus(it.isFocused) },
        placeholder = uiString("file.search")
    )
}

@Composable
private fun NewFileMenu(state: FileUiState, onPrompt: (FilePrompt) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Default.Add, uiString("file.new")) }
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
        IconButton(onClick = { onEvent(FileUiEvent.Favorites.RefreshFavorites); expanded = true }) {
            Icon(Icons.Default.StarBorder, uiString("favorites.title"))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(max = 360.dp)) {
            if (state.favorites.isEmpty()) {
                DropdownMenuItem(text = { Text(uiString("favorites.empty")) }, enabled = false, onClick = {})
            }
            for (path in state.favorites) {
                DropdownMenuItem(
                    text = { Text(path, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        IconButton(onClick = { onEvent(FileUiEvent.Favorites.ToggleFavorite(path)) }) {
                            Icon(Icons.Default.Close, uiString("favorites.cancel"))
                        }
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
private fun DirectoryMenu(state: FileUiState, onEvent: (FileUiEvent) -> Unit, onPrompt: (FilePrompt) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, uiString("action.more")) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(uiString("file.selection.mode")) },
                onClick = { expanded = false; onEvent(FileUiEvent.UI.ToggleSelectionMode) }
            )
            DropdownMenuItem(
                text = { Text(uiString("file.copyPath")) },
                onClick = {
                    expanded = false
                    ClipboardUtil.setSysClipboardText(state.parentPath)
                    onEvent(FileUiEvent.UI.Toast(uiString("file.copyPath.success")))
                }
            )
            DropdownMenuItem(
                text = { Text(uiString("file.jumpToClipboard")) },
                onClick = { expanded = false; onEvent(FileUiEvent.Navigation.JumpToClipboardPath) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = {
                    Text(
                        uiString(if (state.filterStr.isBlank()) "file.deleteVisible" else "file.deleteFiltered"),
                        color = if (state.children.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error
                    )
                },
                enabled = state.children.isNotEmpty() && !state.isLoading,
                onClick = { expanded = false; onPrompt(FilePrompt.Delete(state, state.children)) }
            )
        }
    }
}

@Composable
private fun SelectionToolbar(
    state: FileUiState,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    val files = state.children.filter { it.absolutePath in state.selectedFilePaths }
    val allFavorites = files.isNotEmpty() && files.all { it.absolutePath in state.favorites }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onEvent(FileUiEvent.UI.ToggleSelectionMode) }) {
            Icon(Icons.Default.Close, uiString("file.selection.cancel"))
        }
        Text(uiString("file.selection.count", files.size), modifier = Modifier.weight(1f))
        TextButton(onClick = { onEvent(FileUiEvent.UI.SelectAllFiles) }) { Text(uiString("file.selectAll")) }
        var expanded by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { expanded = true }, enabled = files.isNotEmpty()) {
                Icon(Icons.Default.MoreVert, uiString("action.more"))
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(uiString("file.download")) },
                    onClick = { expanded = false; onOperation(FileUiEvent.FileOperation.DownloadFiles(files)) }
                )
                DropdownMenuItem(
                    text = { Text(uiString(if (allFavorites) "favorites.cancel" else "favorites.add")) },
                    onClick = {
                        expanded = false
                        onEvent(FileUiEvent.Favorites.SetFavorites(files.map { it.absolutePath }.toSet(), !allFavorites))
                    }
                )
                DropdownMenuItem(
                    text = { Text(uiString("file.delete"), color = MaterialTheme.colorScheme.error) },
                    onClick = { expanded = false; onPrompt(FilePrompt.Delete(state, files)) }
                )
            }
        }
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
