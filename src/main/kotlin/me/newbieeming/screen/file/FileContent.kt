package me.newbieeming.screen.file

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import com.android.ddmlib.FileListingService
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens

internal enum class FileSortColumn { Name, Size, Modified }

internal data class FileSortState(
    val column: FileSortColumn = FileSortColumn.Name,
    val ascending: Boolean = true
)

private val sizeWidth = 84.dp
private val timeWidth = 136.dp
private val permWidth = 104.dp
private val trailingActionWidth = 32.dp
private val scrollbarReserve = 10.dp

@Composable
internal fun FileColumnLabels(
    showDetailsColumns: Boolean,
    showPermissions: Boolean,
    selecting: Boolean,
    sort: FileSortState,
    onSortChange: (FileSortColumn) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val leadingWidth = if (selecting) 62.dp else 30.dp

    Column(Modifier.fillMaxWidth().background(tokens.panel)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(start = 12.dp + leadingWidth, end = 12.dp + trailingActionWidth + scrollbarReserve),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SortableColumnHeader(
                label = uiString("file.column.name"),
                active = sort.column == FileSortColumn.Name,
                ascending = sort.ascending,
                alignEnd = false,
                modifier = Modifier.weight(1f),
                onClick = { onSortChange(FileSortColumn.Name) }
            )
            if (showDetailsColumns) {
                SortableColumnHeader(
                    label = uiString("file.column.size"),
                    active = sort.column == FileSortColumn.Size,
                    ascending = sort.ascending,
                    alignEnd = true,
                    modifier = Modifier.width(sizeWidth),
                    onClick = { onSortChange(FileSortColumn.Size) }
                )
                SortableColumnHeader(
                    label = uiString("file.column.modified"),
                    active = sort.column == FileSortColumn.Modified,
                    ascending = sort.ascending,
                    alignEnd = false,
                    modifier = Modifier.width(timeWidth).padding(start = 12.dp),
                    onClick = { onSortChange(FileSortColumn.Modified) }
                )
            }
            if (showPermissions) {
                Text(
                    text = uiString("file.column.permissions"),
                    modifier = Modifier.width(permWidth).padding(start = 12.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
    }
}

@Composable
private fun SortableColumnHeader(
    label: String,
    active: Boolean,
    ascending: Boolean,
    alignEnd: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    Row(
        modifier = modifier
            .fillMaxHeight()
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active || hovered) tokens.ink else tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (active) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (ascending) "▴" else "▾",
                fontSize = 10.sp,
                color = tokens.accent
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileContent(
    file: DeviceFileEntry,
    showDetailsColumns: Boolean,
    showPermissions: Boolean,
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
    val tokens = LocalDesktopTokens.current
    var menuOpen by remember(file.absolutePath) { mutableStateOf(false) }
    var menuPosition by remember(file.absolutePath) { mutableStateOf<Offset?>(null) }
    val sizeLabel = if (file.isDirectory) "—" else file.size.toLongOrNull()?.let(::fileSize) ?: "—"
    val timestamp = "${file.date} ${file.time}".trim()
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val rowBackground = when {
        selected || inspected -> tokens.accentSoft
        hovered -> tokens.controlFill
        else -> Color.Transparent
    }
    val monoStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.5.sp,
        fontFeatureSettings = "tnum",
        color = tokens.muted
    )
    val (iconVector, iconTint) = fileSemanticIcon(file, tokens)

    val dismissMenu: () -> Unit = { menuOpen = false }
    val menuContent: @Composable ColumnScope.() -> Unit = {
        DropdownMenuItem(text = { Text(uiString("file.details")) }, onClick = { dismissMenu(); onInspect() })
        DropdownMenuItem(
            text = { Text(uiString("file.copyPath")) },
            onClick = {
                dismissMenu()
                onEvent(FileUiEvent.UI.CopyPath(file.absolutePath))
            }
        )
        DropdownMenuItem(
            text = { Text(uiString(if (favorite) "favorites.cancel" else "favorites.add")) },
            onClick = { dismissMenu(); onEvent(FileUiEvent.Favorites.ToggleFavorite(file.absolutePath)) }
        )
        DropdownMenuItem(
            text = { Text(uiString("file.download")) },
            onClick = { dismissMenu(); onOperation(FileUiEvent.FileOperation.DownloadFiles(listOf(file))) }
        )
        DropdownMenuItem(text = { Text(uiString("file.rename")) }, onClick = { dismissMenu(); onRename() })
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(uiString("file.delete"), color = tokens.statusDanger) },
            onClick = { dismissMenu(); onDelete() }
        )
    }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .background(rowBackground)
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        when {
                            selecting -> onEvent(FileUiEvent.UI.ToggleFileSelection(file.absolutePath))
                            file.isDirectory -> onEvent(FileUiEvent.Navigation.NavigateToPath(file.absolutePath))
                            else -> onInspect()
                        }
                    },
                    onLongClick = { onEvent(FileUiEvent.UI.EnterSelectionMode(file.absolutePath)) }
                )
                .pointerInput(file.absolutePath) {
                    detectTapGestures(
                        matcher = PointerMatcher.mouse(PointerButton.Secondary),
                        onTap = { position ->
                            menuPosition = position
                            menuOpen = true
                        }
                    )
                }
                .padding(start = 12.dp, end = 12.dp + scrollbarReserve, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selecting) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onEvent(FileUiEvent.UI.ToggleFileSelection(file.absolutePath)) }
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = uiString(fileKindKey(file.type)),
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = file.name,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    fontWeight = if (file.isDirectory) FontWeight.Medium else FontWeight.Normal,
                    color = tokens.ink
                )
                if (favorite) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = uiString("favorites.title"),
                        tint = tokens.fileIcons.favorite,
                        modifier = Modifier.padding(start = 6.dp).size(13.dp)
                    )
                }
            }

            if (showDetailsColumns) {
                Text(
                    text = sizeLabel,
                    modifier = Modifier.width(sizeWidth),
                    textAlign = TextAlign.End,
                    style = monoStyle,
                    maxLines = 1
                )
                Text(
                    text = timestamp,
                    modifier = Modifier.width(timeWidth).padding(start = 12.dp),
                    style = monoStyle,
                    maxLines = 1
                )
            }
            if (showPermissions) {
                Text(
                    text = file.permissions.ifBlank { "—" },
                    modifier = Modifier.width(permWidth).padding(start = 12.dp),
                    style = monoStyle,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier.width(trailingActionWidth),
                contentAlignment = Alignment.CenterEnd
            ) {
                val moreLabel = uiString("action.moreFor", file.name)
                val btnInteraction = remember { MutableInteractionSource() }
                val btnHovered by btnInteraction.collectIsHoveredAsState()
                val btnShape = RoundedCornerShape(tokens.controlRadius)
                FileTooltip(moreLabel) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(btnShape)
                            .background(if (btnHovered) tokens.card else Color.Transparent)
                            .hoverable(btnInteraction)
                            .clickable {
                                menuPosition = null
                                menuOpen = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = moreLabel,
                            tint = if (btnHovered) tokens.ink else tokens.muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = menuOpen && menuPosition == null,
                    onDismissRequest = dismissMenu,
                    content = menuContent
                )
            }
        }

        menuPosition?.let { position ->
            // A zero-size anchor lets the menu position itself around the click.
            Box(Modifier.absoluteOffset { position.round() }) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = dismissMenu, content = menuContent)
            }
        }
    }
}

internal fun fileSemanticIcon(
    entry: DeviceFileEntry,
    tokens: DesktopTokens
): Pair<ImageVector, Color> {
    val palette = tokens.fileIcons
    if (entry.isDirectory) {
        return Icons.Filled.Folder to palette.folder
    }
    return when (entry.name.substringAfterLast('.', missingDelimiterValue = "").lowercase()) {
        "apk", "aab", "xapk" ->
            Icons.Filled.Android to palette.apk
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg" ->
            Icons.Filled.Image to palette.image
        "mp4", "mkv", "mov" ->
            Icons.Filled.Movie to palette.media
        "mp3", "wav", "flac" ->
            Icons.Filled.AudioFile to palette.media
        "zip", "tar", "gz", "7z", "rar", "jar" ->
            Icons.Filled.FolderZip to palette.archive
        "json", "xml", "yml", "yaml", "properties", "sh", "kt", "java", "py", "prop" ->
            Icons.Outlined.DataObject to palette.code
        "md", "pdf", "doc", "docx" ->
            Icons.Filled.Description to palette.document
        "log", "txt", "trace", "perfetto" ->
            Icons.AutoMirrored.Outlined.Article to palette.log
        else ->
            Icons.AutoMirrored.Outlined.InsertDriveFile to tokens.muted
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
