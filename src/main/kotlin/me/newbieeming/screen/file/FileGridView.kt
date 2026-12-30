package me.newbieeming.screen.file

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.theme.LocalDesktopTokens
import kotlin.math.floor
import kotlin.math.roundToInt

private const val BASE_ICON_SIZE_DP = 48f
private const val BASE_WELL_WIDTH_DP = 60f
private const val BASE_WELL_HEIGHT_DP = 54f
private const val BASE_CELL_MIN_WIDTH_DP = 92f
private const val BASE_COL_GAP_DP = 12f
private const val BASE_ROW_GAP_DP = 16f
private const val GAP_FIXED_WEIGHT = 0.85f
private const val GAP_ZOOM_WEIGHT = 0.15f

private val WELL_CORNER_RADIUS = 6.dp
private val WELL_TO_LABEL_GAP = 4.dp
private val WELL_FOCUS_BORDER_WIDTH = 1.5.dp
private val LABEL_PILL_RADIUS = 4.dp
private val LABEL_PILL_HORIZONTAL_PADDING = 6.dp
private val LABEL_PILL_VERTICAL_PADDING = 1.5.dp
private val GRID_HORIZONTAL_PADDING = 14.dp
private val GRID_TOP_PADDING = 16.dp
private val GRID_BOTTOM_PADDING = 18.dp
private val SORT_BAR_HORIZONTAL_PADDING = 18.dp
private val SORT_BAR_ITEM_GAP = 18.dp

private val CHECK_BADGE_SIZE = 15.dp
private val CHECK_BADGE_ICON_SIZE = 10.dp
private val CHECK_BADGE_INSET = 3.dp
private val MORE_BUTTON_SIZE = 18.dp
private val MORE_ICON_SIZE = 12.dp
private val MORE_BUTTON_INSET = 2.dp
private val FAVORITE_STAR_SIZE = 12.dp
private val FAVORITE_STAR_INSET = 3.dp

private const val HOVER_WELL_ALPHA_DARK = 0.045f
private const val HOVER_WELL_ALPHA_LIGHT = 0.035f
private const val SELECTED_WELL_ALPHA_DARK = 0.12f
private const val SELECTED_WELL_ALPHA_LIGHT = 0.075f
private const val CHECK_RING_ALPHA_DARK = 0.42f
private const val CHECK_RING_ALPHA_LIGHT = 0.28f
private const val CHECK_BG_ALPHA_DARK = 0.72f
private const val CHECK_BG_ALPHA_LIGHT = 0.88f
private const val META_TEXT_ALPHA = 0.72f
private const val HUD_BG_ALPHA = 0.94f
private const val PERCENT_MULTIPLIER = 100f

private val ZOOM_HUD_PADDING = 12.dp
private val ZOOM_HUD_HORIZONTAL_INSET = 10.dp
private val ZOOM_HUD_VERTICAL_INSET = 4.dp
private val ZOOM_HUD_SHADOW_ELEVATION = 4.dp

/**
 * 渲染图标视图顶部的轻量排序栏，仅保留排序列与条目总数，不展示常驻缩放控件
 *
 * @param totalCount 当前目录可见条目总数
 * @param sort 当前排序状态
 * @param onSortChange 点击切换排序列回调
 */
@Composable
internal fun FileGridSortBar(
    totalCount: Int,
    sort: FileSortState,
    onSortChange: (FileSortColumn) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Column(Modifier.fillMaxWidth().background(tokens.panel)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(fileHeaderBarHeight)
                .padding(horizontal = SORT_BAR_HORIZONTAL_PADDING),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SORT_BAR_ITEM_GAP)
            ) {
                SortableColumnHeader(
                    label = uiString("file.column.name"),
                    active = sort.column == FileSortColumn.Name,
                    ascending = sort.ascending,
                    alignEnd = false,
                    onClick = { onSortChange(FileSortColumn.Name) }
                )
                SortableColumnHeader(
                    label = uiString("file.column.size"),
                    active = sort.column == FileSortColumn.Size,
                    ascending = sort.ascending,
                    alignEnd = false,
                    onClick = { onSortChange(FileSortColumn.Size) }
                )
                SortableColumnHeader(
                    label = uiString("file.column.modified"),
                    active = sort.column == FileSortColumn.Modified,
                    ascending = sort.ascending,
                    alignEnd = false,
                    onClick = { onSortChange(FileSortColumn.Modified) }
                )
            }
            Text(
                text = uiString("file.itemCount", totalCount),
                fontSize = 11.5.sp,
                color = tokens.muted,
                maxLines = 1
            )
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
    }
}

/**
 * 渲染 macOS Finder 风格的图标网格视图，支持 4:1 图字比、无极滚轮缩放与锚点位置保持
 *
 * @param entries 已排序的当前目录条目列表
 * @param gridState 网格滚动状态
 * @param zoom 当前图标缩放比例（0.70f..1.80f）
 * @param showZoomHud 当前是否展示右下角短暂缩放比例 HUD
 * @param selectedPaths 当前已选中的条目路径集合
 * @param focusedPath 当前键盘焦点所在条目路径
 * @param isSelectionMode 是否处于显式多选模式
 * @param favorites 收藏路径列表
 * @param canModify 是否允许重命名与删除
 * @param onWheelZoom 拦截到修饰键+滚轮时的纵向增量回调
 * @param onColumnCountChange 实际渲染列数变更回调，供键盘方向键导航使用
 * @param onPrimaryClick 单击条目回调（参数依次为条目、shiftHeld、shortcutHeld）
 * @param onDoubleClick 双击条目回调
 * @param onLongPress 长按条目进入多选回调
 * @param onToggleCheckbox 角落勾选框点击回调
 * @param onCheckboxFocusChange 勾选框焦点变化回调
 * @param onEvent 普通 UI 与收藏事件回调
 * @param onOperation 文件传输/删除操作回调
 * @param onInspect 打开文件详情回调
 * @param onPreview 打开独立预览回调
 * @param onRename 打开重命名弹窗回调
 * @param onDelete 打开删除确认弹窗回调
 * @param modifier 外层布局修饰符
 */
@Composable
internal fun FileGridView(
    entries: List<DeviceFileEntry>,
    gridState: LazyGridState,
    zoom: Float,
    showZoomHud: Boolean,
    selectedPaths: Set<String>,
    focusedPath: String?,
    isSelectionMode: Boolean,
    favorites: List<String>,
    canModify: Boolean,
    onWheelZoom: (Float) -> Unit,
    onColumnCountChange: (Int) -> Unit,
    onPrimaryClick: (DeviceFileEntry, Boolean, Boolean) -> Unit,
    onDoubleClick: (DeviceFileEntry) -> Unit,
    onLongPress: (DeviceFileEntry) -> Unit,
    onToggleCheckbox: (DeviceFileEntry) -> Unit,
    onCheckboxFocusChange: (Boolean) -> Unit,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onInspect: (DeviceFileEntry) -> Unit,
    onPreview: (DeviceFileEntry) -> Unit,
    onRename: (DeviceFileEntry) -> Unit,
    onDelete: (DeviceFileEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = rememberGridMetrics(zoom)
    val favoriteSet = remember(favorites) { favorites.toSet() }
    val inMultiSelect = isSelectionMode || selectedPaths.size > 1

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .gridWheelZoomInput(onWheelZoom)
    ) {
        val columnCount = computeGridColumnCount(maxWidth, metrics.cellMinWidth, metrics.colSpacing)
        GridAnchorPreserver(
            columnCount = columnCount,
            entries = entries,
            focusedPath = focusedPath,
            gridState = gridState,
            onColumnCountChange = onColumnCountChange
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(columnCount),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = GRID_HORIZONTAL_PADDING,
                top = GRID_TOP_PADDING,
                end = GRID_HORIZONTAL_PADDING + fileListEndInset,
                bottom = GRID_BOTTOM_PADDING
            ),
            horizontalArrangement = Arrangement.spacedBy(metrics.colSpacing),
            verticalArrangement = Arrangement.spacedBy(metrics.rowSpacing)
        ) {
            items(entries, key = { it.absolutePath }) { entry ->
                FileGridTile(
                    file = entry,
                    metrics = metrics,
                    selected = entry.absolutePath in selectedPaths,
                    focused = entry.absolutePath == focusedPath,
                    favorite = entry.absolutePath in favoriteSet,
                    showMeta = zoom >= GRID_ZOOM_META_REVEAL,
                    inMultiSelect = inMultiSelect,
                    canModify = canModify,
                    onPrimaryClick = { shift, shortcut -> onPrimaryClick(entry, shift, shortcut) },
                    onDoubleClick = { onDoubleClick(entry) },
                    onLongPress = { onLongPress(entry) },
                    onToggleCheckbox = { onToggleCheckbox(entry) },
                    onCheckboxFocusChange = onCheckboxFocusChange,
                    onEvent = onEvent,
                    onOperation = onOperation,
                    onInspect = { onInspect(entry) },
                    onPreview = { onPreview(entry) },
                    onRename = { onRename(entry) },
                    onDelete = { onDelete(entry) }
                )
            }
        }

        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(gridState),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(vertical = 6.dp, horizontal = 3.dp)
        )

        GridZoomHud(
            visible = showZoomHud,
            zoom = zoom,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(ZOOM_HUD_PADDING)
        )
    }
}

@Composable
private fun Modifier.gridWheelZoomInput(onWheelZoom: (Float) -> Unit): Modifier {
    val currentOnWheelZoom by rememberUpdatedState(onWheelZoom)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll || !event.keyboardModifiers.hasFileShortcutModifier()) {
                    continue
                }
                val deltaY = event.changes.fold(0f) { acc, change -> acc + change.scrollDelta.y }
                if (deltaY != 0f) {
                    event.changes.forEach { it.consume() }
                    currentOnWheelZoom(deltaY)
                }
            }
        }
    }
}

@Composable
private fun GridAnchorPreserver(
    columnCount: Int,
    entries: List<DeviceFileEntry>,
    focusedPath: String?,
    gridState: LazyGridState,
    onColumnCountChange: (Int) -> Unit
) {
    var previousColumns by remember { mutableStateOf(columnCount) }
    var anchorPath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(gridState.firstVisibleItemIndex, focusedPath, entries) {
        anchorPath = focusedPath ?: entries.getOrNull(gridState.firstVisibleItemIndex)?.absolutePath
    }

    LaunchedEffect(columnCount) {
        onColumnCountChange(columnCount)
        if (columnCount != previousColumns && entries.isNotEmpty()) {
            val anchorIndex = resolveGridAnchorIndex(entries, focusedPath ?: anchorPath, gridState.firstVisibleItemIndex)
            gridState.scrollToItem(anchorIndex)
        }
        previousColumns = columnCount
    }
}

private fun resolveGridAnchorIndex(
    entries: List<DeviceFileEntry>,
    anchorPath: String?,
    fallbackIndex: Int
): Int {
    val matchedIndex = anchorPath?.let { path -> entries.indexOfFirst { it.absolutePath == path } } ?: -1
    return if (matchedIndex >= 0) matchedIndex else fallbackIndex.coerceIn(0, entries.lastIndex)
}

private data class FileGridMetrics(
    val iconSize: Dp,
    val wellWidth: Dp,
    val wellHeight: Dp,
    val cellMinWidth: Dp,
    val colSpacing: Dp,
    val rowSpacing: Dp
)

private fun rememberGridMetrics(zoom: Float): FileGridMetrics {
    val gapFactor = GAP_FIXED_WEIGHT + GAP_ZOOM_WEIGHT * zoom
    return FileGridMetrics(
        iconSize = (BASE_ICON_SIZE_DP * zoom).dp,
        wellWidth = (BASE_WELL_WIDTH_DP * zoom).dp,
        wellHeight = (BASE_WELL_HEIGHT_DP * zoom).dp,
        cellMinWidth = (BASE_CELL_MIN_WIDTH_DP * zoom).dp,
        colSpacing = (BASE_COL_GAP_DP * gapFactor).dp,
        rowSpacing = (BASE_ROW_GAP_DP * gapFactor).dp
    )
}

private fun computeGridColumnCount(availableWidth: Dp, cellMinWidth: Dp, colSpacing: Dp): Int {
    val usable = (availableWidth - GRID_HORIZONTAL_PADDING * 2 - fileListEndInset).coerceAtLeast(cellMinWidth)
    return floor((usable + colSpacing) / (cellMinWidth + colSpacing)).toInt().coerceAtLeast(1)
}

@Composable
private fun FileGridTile(
    file: DeviceFileEntry,
    metrics: FileGridMetrics,
    selected: Boolean,
    focused: Boolean,
    favorite: Boolean,
    showMeta: Boolean,
    inMultiSelect: Boolean,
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
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    var menuOpen by remember(file.absolutePath) { mutableStateOf(false) }
    var menuPosition by remember(file.absolutePath) { mutableStateOf<Offset?>(null) }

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

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(WELL_TO_LABEL_GAP)
        ) {
            GridTileIconWell(
                file = file,
                metrics = metrics,
                selected = selected,
                focused = focused,
                hovered = hovered,
                favorite = favorite,
                selectionStateText = selectionStateText,
                showCheckBadge = hovered || inMultiSelect,
                menuOpen = menuOpen,
                anchoredMenuExpanded = menuOpen && menuPosition == null,
                onToggleCheckbox = onToggleCheckbox,
                onCheckboxFocusChange = onCheckboxFocusChange,
                onOpenMoreMenu = {
                    menuPosition = null
                    menuOpen = true
                },
                onDismissMenu = dismissMenu,
                menuContent = menuContent
            )
            GridFileNameCapsule(name = file.name, selected = selected)
            if (showMeta) {
                GridFileSizeLabel(file = file)
            }
        }

        menuPosition?.let { position ->
            Box(Modifier.align(Alignment.TopStart).absoluteOffset { position.round() }) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = dismissMenu, content = menuContent)
            }
        }
    }
}

@Composable
private fun GridTileIconWell(
    file: DeviceFileEntry,
    metrics: FileGridMetrics,
    selected: Boolean,
    focused: Boolean,
    hovered: Boolean,
    favorite: Boolean,
    selectionStateText: String,
    showCheckBadge: Boolean,
    menuOpen: Boolean,
    anchoredMenuExpanded: Boolean,
    onToggleCheckbox: () -> Unit,
    onCheckboxFocusChange: (Boolean) -> Unit,
    onOpenMoreMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val wellShape = RoundedCornerShape(WELL_CORNER_RADIUS)
    val wellBackground = resolveGridWellBackground(selected, hovered || menuOpen, tokens.isDark)

    Box(
        modifier = Modifier
            .size(width = metrics.wellWidth, height = metrics.wellHeight)
            .clip(wellShape)
            .background(wellBackground)
            .then(
                if (focused) Modifier.border(BorderStroke(WELL_FOCUS_BORDER_WIDTH, tokens.accent), wellShape)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        FileGridIcon(entry = file, iconSize = metrics.iconSize)

        if (showCheckBadge) {
            GridCornerCheckbox(
                fileName = file.name,
                checked = selected,
                selectionStateText = selectionStateText,
                onToggle = onToggleCheckbox,
                onFocusChange = onCheckboxFocusChange,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(CHECK_BADGE_INSET)
            )
        }

        if (hovered || menuOpen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(MORE_BUTTON_INSET)
            ) {
                GridMoreButton(fileName = file.name, onClick = onOpenMoreMenu)
                DropdownMenu(
                    expanded = anchoredMenuExpanded,
                    onDismissRequest = onDismissMenu,
                    content = menuContent
                )
            }
        }

        if (favorite) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = uiString("favorites.title"),
                tint = tokens.fileIcons.favorite,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(FAVORITE_STAR_INSET)
                    .size(FAVORITE_STAR_SIZE)
            )
        }
    }
}

@Composable
private fun GridFileSizeLabel(file: DeviceFileEntry) {
    val tokens = LocalDesktopTokens.current
    val sizeText = if (file.isDirectory) " " else file.size.toLongOrNull()?.let(::fileSize) ?: "—"
    Text(
        text = sizeText,
        style = TextStyle(
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontFeatureSettings = "tnum",
            color = tokens.muted.copy(alpha = META_TEXT_ALPHA)
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )
}

private fun resolveGridWellBackground(selected: Boolean, hovered: Boolean, isDark: Boolean): Color = when {
    selected -> if (isDark) Color.White.copy(alpha = SELECTED_WELL_ALPHA_DARK) else Color.Black.copy(alpha = SELECTED_WELL_ALPHA_LIGHT)
    hovered -> if (isDark) Color.White.copy(alpha = HOVER_WELL_ALPHA_DARK) else Color.Black.copy(alpha = HOVER_WELL_ALPHA_LIGHT)
    else -> Color.Transparent
}

@Composable
private fun GridFileNameCapsule(name: String, selected: Boolean) {
    val tokens = LocalDesktopTokens.current
    var textLayout by remember(name) { mutableStateOf<TextLayoutResult?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LABEL_PILL_HORIZONTAL_PADDING, vertical = LABEL_PILL_VERTICAL_PADDING),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name,
            onTextLayout = { textLayout = it },
            modifier = Modifier.drawBehind {
                val layout = textLayout
                if (selected && layout != null) {
                    drawSelectedLineCapsules(layout, tokens.accent)
                }
            },
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) tokens.onAccent else tokens.ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun DrawScope.drawSelectedLineCapsules(layout: TextLayoutResult, color: Color) {
    val hPad = LABEL_PILL_HORIZONTAL_PADDING.toPx()
    val vPad = LABEL_PILL_VERTICAL_PADDING.toPx()
    val radiusPx = LABEL_PILL_RADIUS.toPx()
    val corner = CornerRadius(radiusPx, radiusPx)
    for (line in 0 until layout.lineCount) {
        val left = layout.getLineLeft(line)
        val right = layout.getLineRight(line)
        if (right <= left) continue
        val top = layout.getLineTop(line)
        val bottom = layout.getLineBottom(line)
        drawRoundRect(
            color = color,
            topLeft = Offset(left - hPad, top - vPad),
            size = Size((right - left) + hPad * 2f, (bottom - top) + vPad * 2f),
            cornerRadius = corner
        )
    }
}

@Composable
private fun GridCornerCheckbox(
    fileName: String,
    checked: Boolean,
    selectionStateText: String,
    onToggle: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val label = uiString("file.a11y.checkbox", fileName)
    var isFocused by remember { mutableStateOf(false) }
    val currentOnFocusChange by rememberUpdatedState(onFocusChange)

    DisposableEffect(Unit) {
        onDispose {
            if (isFocused) currentOnFocusChange(false)
        }
    }

    val ringColor = when {
        checked -> tokens.accent
        tokens.isDark -> Color.White.copy(alpha = CHECK_RING_ALPHA_DARK)
        else -> Color.Black.copy(alpha = CHECK_RING_ALPHA_LIGHT)
    }
    val fillColor = if (checked) {
        tokens.accent
    } else {
        tokens.canvas.copy(alpha = if (tokens.isDark) CHECK_BG_ALPHA_DARK else CHECK_BG_ALPHA_LIGHT)
    }

    Box(
        modifier = modifier
            .size(CHECK_BADGE_SIZE)
            .clip(CircleShape)
            .background(fillColor)
            .border(BorderStroke(1.25.dp, ringColor), CircleShape)
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                currentOnFocusChange(focusState.isFocused)
            }
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onToggle)
            .semantics {
                contentDescription = label
                stateDescription = selectionStateText
            },
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = tokens.onAccent,
                modifier = Modifier.size(CHECK_BADGE_ICON_SIZE)
            )
        }
    }
}

@Composable
private fun GridMoreButton(fileName: String, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val label = uiString("action.moreFor", fileName)

    Box(
        modifier = Modifier
            .size(MORE_BUTTON_SIZE)
            .clip(RoundedCornerShape(LABEL_PILL_RADIUS))
            .background(if (hovered) tokens.controlFill else Color.Transparent)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.MoreVert,
            contentDescription = label,
            tint = if (hovered) tokens.ink else tokens.muted,
            modifier = Modifier.size(MORE_ICON_SIZE)
        )
    }
}

@Composable
private fun GridZoomHud(visible: Boolean, zoom: Float, modifier: Modifier = Modifier) {
    val tokens = LocalDesktopTokens.current
    val percent = (zoom * PERCENT_MULTIPLIER).roundToInt()
    val zoomDesc = uiString("file.a11y.zoomPercent", percent)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = tokens.panel.copy(alpha = HUD_BG_ALPHA),
            border = BorderStroke(1.dp, tokens.rule),
            shadowElevation = ZOOM_HUD_SHADOW_ELEVATION,
            modifier = Modifier.semantics { contentDescription = zoomDesc }
        ) {
            Text(
                text = "$percent%",
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                    color = tokens.ink
                ),
                modifier = Modifier.padding(
                    horizontal = ZOOM_HUD_HORIZONTAL_INSET,
                    vertical = ZOOM_HUD_VERTICAL_INSET
                )
            )
        }
    }
}
