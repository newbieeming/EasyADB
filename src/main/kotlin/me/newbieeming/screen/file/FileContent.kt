package me.newbieeming.screen.file

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

internal const val DOUBLE_CLICK_THRESHOLD_MS = 400L

internal val fileListStartInset = 8.dp
internal val fileListEndInset = 14.dp
internal val fileRowHorizontalPadding = 10.dp
internal val fileHeaderBarHeight = 38.dp
private val fileRowMinHeight = 48.dp
private val fileIconBadgeSize = 30.dp
private val fileIconToNameGap = 12.dp
private val sizeWidth = 76.dp
private val timeWidth = 132.dp
private val permWidth = 92.dp
private val compactTrailingWidth = 32.dp
private val expandedTrailingWidth = 90.dp
private val menuIconSize = 16.dp
private val menuItemGap = 8.dp
private val menuItemHorizontalPadding = 12.dp
private val focusBorderWidth = 1.5.dp
private val checkboxSlotWidth = 32.dp
private const val DISABLED_ALPHA = 0.4f
private const val ICON_BADGE_ALPHA_DARK = 0.15f
private const val ICON_BADGE_ALPHA_LIGHT = 0.12f
private const val PERMISSION_TEXT_ALPHA = 0.85f

/**
 * 为列表行与网格项提供统一的主键单击/修饰键多选、无修饰双击以及右键菜单指针处理
 *
 * @param itemKey 当前条目的稳定唯一键
 * @param onPrimaryClick 主键单击回调（参数依次为 shiftHeld、shortcutHeld）
 * @param onDoubleClick 主键无修饰双击回调
 * @param onLongPress 主键长按进入多选回调
 * @param onSecondaryClick 右键单击回调，携带相对位置
 * @return 附加指针交互处理后的修饰符
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.fileItemPointerInput(
    itemKey: String,
    onPrimaryClick: (shiftHeld: Boolean, shortcutHeld: Boolean) -> Unit,
    onDoubleClick: () -> Unit,
    onLongPress: () -> Unit,
    onSecondaryClick: (Offset) -> Unit
): Modifier {
    val currentWindowInfo by rememberUpdatedState(LocalWindowInfo.current)
    val currentOnPrimaryClick by rememberUpdatedState(onPrimaryClick)
    val currentOnDoubleClick by rememberUpdatedState(onDoubleClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnSecondaryClick by rememberUpdatedState(onSecondaryClick)
    var lastPrimaryClickMs by remember(itemKey) { mutableStateOf(0L) }

    return this
        .pointerInput(itemKey) {
            detectTapGestures(
                matcher = PointerMatcher.mouse(PointerButton.Primary),
                onLongPress = {
                    lastPrimaryClickMs = 0L
                    currentOnLongPress()
                },
                onTap = {
                    val modifiers = currentWindowInfo.keyboardModifiers
                    val shiftHeld = modifiers.isShiftPressed
                    val shortcutHeld = modifiers.hasFileShortcutModifier()
                    val now = System.currentTimeMillis()
                    val isUnmodified = !shiftHeld && !shortcutHeld
                    if (isUnmodified && now - lastPrimaryClickMs <= DOUBLE_CLICK_THRESHOLD_MS) {
                        lastPrimaryClickMs = 0L
                        currentOnDoubleClick()
                    } else {
                        lastPrimaryClickMs = if (isUnmodified) now else 0L
                        currentOnPrimaryClick(shiftHeld, shortcutHeld)
                    }
                }
            )
        }
        .pointerInput(itemKey) {
            detectTapGestures(
                matcher = PointerMatcher.mouse(PointerButton.Secondary),
                onTap = { position -> currentOnSecondaryClick(position) }
            )
        }
}

@Composable
internal fun FileColumnLabels(
    showDetailsColumns: Boolean,
    showPermissions: Boolean,
    showQuickActions: Boolean,
    selecting: Boolean,
    sort: FileSortState,
    onSortChange: (FileSortColumn) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val leadingWidth = (if (selecting) checkboxSlotWidth else 0.dp) + fileIconBadgeSize + fileIconToNameGap
    val trailingWidth = if (showQuickActions && !selecting) expandedTrailingWidth else compactTrailingWidth

    Column(Modifier.fillMaxWidth().background(tokens.panel)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(fileHeaderBarHeight)
                .padding(
                    start = fileListStartInset + fileRowHorizontalPadding + leadingWidth,
                    end = fileListEndInset + fileRowHorizontalPadding + trailingWidth
                ),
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
                    fontSize = 11.5.sp,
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

/**
 * 渲染列表与网格共用的可排序列标题
 *
 * @param label 列名称文案
 * @param active 是否为当前排序列
 * @param ascending 是否为升序排列
 * @param alignEnd 文本是否右对齐
 * @param modifier 外部布局修饰符
 * @param onClick 点击切换排序回调
 */
@Composable
internal fun SortableColumnHeader(
    label: String,
    active: Boolean,
    ascending: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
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
            fontSize = 11.5.sp,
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

/**
 * 渲染列表视图中的单行文件条目，统一支持单击选中、双击打开、修饰键多选与焦点状态
 *
 * @param file 当前文件条目
 * @param showDetailsColumns 是否显示大小与修改时间列
 * @param showPermissions 是否显示权限列
 * @param showQuickActions 是否在悬停时显示快捷操作按钮
 * @param selecting 是否显示行首勾选框列
 * @param selected 当前条目是否处于已选状态
 * @param focused 当前条目是否处于键盘焦点状态
 * @param inspected 当前条目是否正在右侧详情面板展示
 * @param favorite 当前条目是否已收藏
 * @param canModify 是否允许重命名或删除
 * @param onPrimaryClick 主键单击回调（参数依次为 shiftHeld、shortcutHeld）
 * @param onDoubleClick 主键无修饰双击回调
 * @param onLongPress 主键长按进入多选回调
 * @param onToggleCheckbox 勾选框点击回调
 * @param onCheckboxFocusChange 勾选框焦点变化回调
 * @param onEvent 普通 UI 与收藏事件回调
 * @param onOperation 文件传输/删除等操作回调
 * @param onInspect 打开文件详情回调
 * @param onPreview 打开独立预览回调
 * @param onRename 打开重命名弹窗回调
 * @param onDelete 打开删除确认弹窗回调
 */
@Composable
internal fun FileContent(
    file: DeviceFileEntry,
    showDetailsColumns: Boolean,
    showPermissions: Boolean,
    showQuickActions: Boolean,
    selecting: Boolean,
    selected: Boolean,
    focused: Boolean,
    inspected: Boolean,
    favorite: Boolean,
    canModify: Boolean,
    onPrimaryClick: (shiftHeld: Boolean, shortcutHeld: Boolean) -> Unit,
    onDoubleClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleCheckbox: () -> Unit,
    onCheckboxFocusChange: (Boolean) -> Unit,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onInspect: () -> Unit,
    onPreview: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    var menuOpen by remember(file.absolutePath) { mutableStateOf(false) }
    var menuPosition by remember(file.absolutePath) { mutableStateOf<Offset?>(null) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val activeRow = hovered || menuOpen

    val rowShape = RoundedCornerShape((tokens.controlRadius + 2.dp).coerceAtMost(8.dp))
    val rowBackground = resolveListRowBackground(selected || inspected, activeRow, tokens)
    val itemDescription = "${file.name}, ${uiString(fileKindKey(file.type))}"
    val selectionStateText = uiString(if (selected) "file.a11y.selected" else "file.a11y.unselected")
    val dismissMenu: () -> Unit = { menuOpen = false }
    val menuContent: @Composable ColumnScope.() -> Unit = {
        FileContextMenuItems(
            file = file,
            favorite = favorite,
            canModify = canModify,
            onDismiss = dismissMenu,
            onEvent = onEvent,
            onOperation = onOperation,
            onInspect = onInspect,
            onPreview = onPreview,
            onRename = onRename,
            onDelete = onDelete
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = fileListStartInset, end = fileListEndInset)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = fileRowMinHeight)
                .clip(rowShape)
                .background(rowBackground)
                .then(
                    if (focused) Modifier.border(BorderStroke(focusBorderWidth, tokens.accent), rowShape)
                    else Modifier
                )
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .semantics {
                    contentDescription = itemDescription
                    stateDescription = selectionStateText
                    semanticsSelected = selected
                }
                .fileItemPointerInput(
                    itemKey = file.absolutePath,
                    onPrimaryClick = onPrimaryClick,
                    onDoubleClick = onDoubleClick,
                    onLongPress = onLongPress,
                    onSecondaryClick = { position ->
                        menuPosition = position
                        menuOpen = true
                    }
                )
                .padding(horizontal = fileRowHorizontalPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selecting) {
                FileRowCheckbox(
                    fileName = file.name,
                    selected = selected,
                    selectionStateText = selectionStateText,
                    onToggle = onToggleCheckbox,
                    onFocusChange = onCheckboxFocusChange
                )
            }
            FileRowLeadingIcon(file = file, shape = rowShape)
            FileRowNameSection(file = file, favorite = favorite, modifier = Modifier.weight(1f))
            FileRowMetadataColumns(
                file = file,
                showDetailsColumns = showDetailsColumns,
                showPermissions = showPermissions
            )
            FileRowTrailingActions(
                file = file,
                showQuickActions = showQuickActions && !selecting,
                activeRow = activeRow,
                menuExpanded = menuOpen && menuPosition == null,
                onOpenMenu = {
                    menuPosition = null
                    menuOpen = true
                },
                onDismissMenu = dismissMenu,
                onDownload = { onOperation(FileUiEvent.FileOperation.DownloadFiles(listOf(file))) },
                onCopyPath = { onEvent(FileUiEvent.UI.CopyPath(file.absolutePath)) },
                menuContent = menuContent
            )
        }

        menuPosition?.let { position ->
            // 零尺寸锚点用于将右键菜单定位到指针点击处
            Box(Modifier.absoluteOffset { position.round() }) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = dismissMenu, content = menuContent)
            }
        }
    }
}

private fun resolveListRowBackground(
    highlighted: Boolean,
    hovered: Boolean,
    tokens: DesktopTokens
): Color = when {
    highlighted -> tokens.accentSoft
    hovered -> tokens.controlFill
    else -> Color.Transparent
}

@Composable
private fun FileRowCheckbox(
    fileName: String,
    selected: Boolean,
    selectionStateText: String,
    onToggle: () -> Unit,
    onFocusChange: (Boolean) -> Unit
) {
    val checkboxLabel = uiString("file.a11y.checkbox", fileName)
    var isFocused by remember { mutableStateOf(false) }
    val currentOnFocusChange by rememberUpdatedState(onFocusChange)

    DisposableEffect(Unit) {
        onDispose {
            if (isFocused) currentOnFocusChange(false)
        }
    }

    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        Checkbox(
            checked = selected,
            onCheckedChange = { onToggle() },
            modifier = Modifier
                .onFocusChanged { focusState ->
                    isFocused = focusState.isFocused
                    currentOnFocusChange(focusState.isFocused)
                }
                .semantics {
                    contentDescription = checkboxLabel
                    stateDescription = selectionStateText
                }
        )
    }
    Spacer(Modifier.width(8.dp))
}

@Composable
private fun FileRowLeadingIcon(file: DeviceFileEntry, shape: RoundedCornerShape) {
    val tokens = LocalDesktopTokens.current
    val (iconVector, iconTint) = fileSemanticIcon(file, tokens)
    val badgeAlpha = if (tokens.isDark) ICON_BADGE_ALPHA_DARK else ICON_BADGE_ALPHA_LIGHT
    Box(
        modifier = Modifier
            .size(fileIconBadgeSize)
            .clip(shape)
            .background(iconTint.copy(alpha = badgeAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = iconVector,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
    }
    Spacer(Modifier.width(fileIconToNameGap))
}

@Composable
private fun FileRowNameSection(
    file: DeviceFileEntry,
    favorite: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = file.name,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.5.sp,
            fontWeight = if (file.isDirectory) FontWeight.Medium else FontWeight.Normal,
            color = tokens.ink
        )
        if (favorite) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = uiString("favorites.title"),
                tint = tokens.fileIcons.favorite,
                modifier = Modifier.padding(start = 6.dp).size(14.dp)
            )
        }
    }
}

@Composable
private fun FileRowMetadataColumns(
    file: DeviceFileEntry,
    showDetailsColumns: Boolean,
    showPermissions: Boolean
) {
    val tokens = LocalDesktopTokens.current
    val monoStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        fontFeatureSettings = "tnum",
        color = tokens.muted
    )
    if (showDetailsColumns) {
        val sizeLabel = if (file.isDirectory) "—" else file.size.toLongOrNull()?.let(::fileSize) ?: "—"
        val timestamp = "${file.date} ${file.time}".trim()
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
            style = monoStyle.copy(color = tokens.muted.copy(alpha = PERMISSION_TEXT_ALPHA)),
            maxLines = 1
        )
    }
}

@Composable
private fun FileRowTrailingActions(
    file: DeviceFileEntry,
    showQuickActions: Boolean,
    activeRow: Boolean,
    menuExpanded: Boolean,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onDownload: () -> Unit,
    onCopyPath: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit
) {
    val trailingWidth = if (showQuickActions) expandedTrailingWidth else compactTrailingWidth
    Row(
        modifier = Modifier.width(trailingWidth),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End)
    ) {
        if (showQuickActions && activeRow) {
            FileRowActionButton(
                icon = Icons.Outlined.Download,
                label = uiString("file.download"),
                onClick = onDownload
            )
            FileRowActionButton(
                icon = Icons.Outlined.ContentCopy,
                label = uiString("file.copyPath"),
                onClick = onCopyPath
            )
        }
        Box {
            FileRowActionButton(
                icon = Icons.Default.MoreVert,
                label = uiString("action.moreFor", file.name),
                onClick = onOpenMenu
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = onDismissMenu,
                content = menuContent
            )
        }
    }
}

/**
 * 渲染列表视图与图标视图共享的右键及更多菜单项
 *
 * @param file 目标文件条目
 * @param favorite 是否已收藏
 * @param canModify 是否允许重命名与删除
 * @param onDismiss 关闭菜单回调
 * @param onEvent 普通 UI 与收藏事件回调
 * @param onOperation 文件传输/删除事件回调
 * @param onInspect 打开文件详情回调
 * @param onPreview 打开独立预览回调
 * @param onRename 打开重命名弹窗回调
 * @param onDelete 打开删除确认弹窗回调
 */
@Composable
internal fun ColumnScope.FileContextMenuItems(
    file: DeviceFileEntry,
    favorite: Boolean,
    canModify: Boolean,
    onDismiss: () -> Unit,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onInspect: () -> Unit,
    onPreview: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    if (!file.isDirectory) {
        FileMenuItem(
            label = uiString("file.preview"),
            icon = Icons.Outlined.Visibility,
            onClick = { onDismiss(); onPreview() }
        )
    }
    FileMenuItem(
        label = uiString("file.details"),
        icon = Icons.Outlined.Info,
        onClick = { onDismiss(); onInspect() }
    )
    FileMenuItem(
        label = uiString("file.copyPath"),
        icon = Icons.Outlined.ContentCopy,
        onClick = {
            onDismiss()
            onEvent(FileUiEvent.UI.CopyPath(file.absolutePath))
        }
    )
    FileMenuItem(
        label = uiString(if (favorite) "favorites.cancel" else "favorites.add"),
        icon = if (favorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
        iconTint = if (favorite) tokens.fileIcons.favorite else tokens.muted,
        onClick = { onDismiss(); onEvent(FileUiEvent.Favorites.ToggleFavorite(file.absolutePath)) }
    )
    FileMenuItem(
        label = uiString("file.download"),
        icon = Icons.Outlined.Download,
        onClick = { onDismiss(); onOperation(FileUiEvent.FileOperation.DownloadFiles(listOf(file))) }
    )
    FileMenuItem(
        label = uiString("file.rename"),
        icon = Icons.Outlined.Edit,
        enabled = canModify,
        onClick = { onDismiss(); onRename() }
    )
    HorizontalDivider()
    val dangerTint = if (canModify) tokens.statusDanger else tokens.muted.copy(alpha = DISABLED_ALPHA)
    FileMenuItem(
        label = uiString("file.delete"),
        icon = Icons.Outlined.DeleteOutline,
        enabled = canModify,
        textColor = dangerTint,
        iconTint = dangerTint,
        onClick = { onDismiss(); onDelete() }
    )
}

@Composable
private fun FileMenuItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    textColor: Color = LocalDesktopTokens.current.ink,
    iconTint: Color = LocalDesktopTokens.current.muted,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val resolvedTextColor = if (enabled) textColor else tokens.muted.copy(alpha = DISABLED_ALPHA)
    val resolvedIconTint = if (enabled) iconTint else tokens.muted.copy(alpha = DISABLED_ALPHA)
    DropdownMenuItem(
        enabled = enabled,
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(menuItemGap)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = resolvedIconTint,
                    modifier = Modifier.size(menuIconSize)
                )
                Text(text = label, color = resolvedTextColor)
            }
        },
        contentPadding = PaddingValues(horizontal = menuItemHorizontalPadding, vertical = 0.dp),
        onClick = onClick
    )
}

@Composable
private fun FileRowActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    FileTooltip(label) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(shape)
                .background(if (hovered) tokens.card else Color.Transparent)
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (hovered) tokens.ink else tokens.muted,
                modifier = Modifier.size(16.dp)
            )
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
