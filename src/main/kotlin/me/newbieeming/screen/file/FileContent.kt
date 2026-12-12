package me.newbieeming.screen.file

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.ddmlib.FileListingService
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.screen.tasks.fileSize

private val sizeWidth = 100.dp
private val timeWidth = 148.dp

@Composable
internal fun FileColumnLabels(wide: Boolean, selecting: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, contentColor = colors.onSurfaceVariant) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp)
                .padding(start = if (selecting) 80.dp else 56.dp, end = 68.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(uiString("file.column.name"), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            if (wide) {
                Text(
                    uiString("file.column.size"), modifier = Modifier.width(sizeWidth),
                    textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium
                )
                Text(
                    uiString("file.column.modified"), modifier = Modifier.width(timeWidth).padding(start = 16.dp),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FileContent(
    file: DeviceFileEntry,
    wide: Boolean,
    selecting: Boolean,
    selected: Boolean,
    inspected: Boolean,
    favorite: Boolean,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onInspect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember(file.absolutePath) { mutableStateOf(false) }
    val sizeLabel = if (file.isDirectory) "—" else file.size.toLongOrNull()?.let(::fileSize) ?: "—"
    val timestamp = "${file.date} ${file.time}"
    val colors = MaterialTheme.colorScheme

    ListItem(
        onClick = {
            when {
                selecting -> onEvent(FileUiEvent.UI.ToggleFileSelection(file.absolutePath))
                file.isDirectory -> onEvent(FileUiEvent.Navigation.NavigateToPath(file.absolutePath))
                else -> onInspect()
            }
        },
        modifier = Modifier.heightIn(min = 56.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        onLongClick = { onEvent(FileUiEvent.UI.EnterSelectionMode(file.absolutePath)) },
        colors = ListItemDefaults.colors(containerColor = if (selected || inspected) colors.secondaryContainer else colors.surface),
        leadingContent = {
            if (selecting) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onEvent(FileUiEvent.UI.ToggleFileSelection(file.absolutePath)) }
                )
            } else {
                Icon(
                    if (file.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                    uiString(fileKindKey(file.type)),
                    tint = if (file.isDirectory) colors.primary else colors.onSurfaceVariant
                )
            }
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, uiString("action.moreFor", file.name))
                }
                DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(uiString("file.details")) }, onClick = { menuOpen = false; onInspect() })
                    DropdownMenuItem(
                        text = { Text(uiString("file.copyPath")) },
                        onClick = {
                            menuOpen = false
                            ClipboardUtil.setSysClipboardText(file.absolutePath)
                            onEvent(FileUiEvent.UI.Toast(uiString("file.copyPath.success")))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(uiString(if (favorite) "favorites.cancel" else "favorites.add")) },
                        onClick = { menuOpen = false; onEvent(FileUiEvent.Favorites.ToggleFavorite(file.absolutePath)) }
                    )
                    DropdownMenuItem(
                        text = { Text(uiString("file.download")) },
                        onClick = { menuOpen = false; onOperation(FileUiEvent.FileOperation.DownloadFiles(listOf(file))) }
                    )
                    DropdownMenuItem(text = { Text(uiString("file.rename")) }, onClick = { menuOpen = false; onRename() })
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(uiString("file.delete"), color = colors.error) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                file.name, modifier = Modifier.weight(1f), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium
            )
            if (favorite) Icon(
                Icons.Outlined.Star, uiString("favorites.title"), tint = colors.primary,
                modifier = Modifier.padding(horizontal = 4.dp).size(16.dp)
            )
            if (wide) {
                Text(
                    sizeLabel, modifier = Modifier.width(sizeWidth), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                )
                Text(
                    timestamp, modifier = Modifier.width(timeWidth).padding(start = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

internal fun fileKindKey(type: Int): String = when (type) {
    FileListingService.TYPE_DIRECTORY -> "file.directory"
    FileListingService.TYPE_DIRECTORY_LINK -> "file.directoryLink"
    FileListingService.TYPE_BLOCK -> "file.block"
    FileListingService.TYPE_CHARACTER -> "file.character"
    FileListingService.TYPE_LINK -> "file.link"
    FileListingService.TYPE_SOCKET -> "file.socket"
    FileListingService.TYPE_FIFO -> "file.fifo"
    FileListingService.TYPE_FILE -> "file.file"
    else -> "file.other"
}
