package me.newbieeming.screen.file

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import me.newbieeming.component.DesktopTextInput
import me.newbieeming.component.ProvideFocusDismissRoot
import me.newbieeming.component.WorkspaceSearch
import me.newbieeming.component.registerFocusInput
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.FilePrivilegeMode
import me.newbieeming.theme.LocalDesktopTokens

private val HEADER_HORIZONTAL_PADDING = 14.dp
private val HEADER_VERTICAL_PADDING = 8.dp
private val HEADER_ROW_GAP = 8.dp
private val TOOLBAR_CONTROL_SIZE = 32.dp
private val TOOLBAR_ICON_SIZE = 16.dp
private val TOOLBAR_LABEL_ICON_SIZE = 15.dp
private val TOOLBAR_LABEL_TEXT_SIZE = 12.sp
private val TOOLBAR_BUTTON_HORIZONTAL_PADDING = 10.dp
private val TOOLBAR_BUTTON_GAP = 5.dp
private val TOOLBAR_SEARCH_WIDTH = 260.dp
private val TOOLBAR_DIVIDER_WIDTH = 1.dp
private val TOOLBAR_DIVIDER_HEIGHT = 20.dp
private val TOOLBAR_BORDER_WIDTH = 1.dp
private val HISTORY_BUTTON_GAP = 4.dp
private val SELECTION_BAR_ITEM_GAP = 6.dp
private val SEGMENT_ITEM_WIDTH = 32.dp
private val SEGMENT_INNER_PADDING = 2.dp
private const val DISABLED_ICON_ALPHA = 0.4f
private const val MAX_DELETE_PREVIEW_ITEMS = 4
private val DELETE_DIALOG_MIN_WIDTH = 400.dp
private val DELETE_DIALOG_MAX_WIDTH = 460.dp
private val DELETE_DIALOG_DARK_SHADOW = 12.dp
private val DELETE_DIALOG_LIGHT_SHADOW = 8.dp
private val DELETE_DIALOG_BODY_H_PADDING = 22.dp
private val DELETE_DIALOG_BODY_V_PADDING = 18.dp
private val DELETE_DIALOG_BODY_GAP = 12.dp
private val DELETE_DIALOG_HEADER_BADGE_SIZE = 34.dp
private val DELETE_DIALOG_HEADER_ICON_SIZE = 18.dp
private val DELETE_DIALOG_FOOTER_H_PADDING = 18.dp
private val DELETE_DIALOG_FOOTER_V_PADDING = 12.dp
private val DELETE_DIALOG_BUTTON_HEIGHT = 34.dp
private val DELETE_PREVIEW_ICON_SIZE = 14.dp
private val DELETE_PREVIEW_SCROLLBAR_BOTTOM_PAD = 10.dp
private val DELETE_PREVIEW_SCROLLBAR_INSET = 4.dp
private const val DELETE_FOOTER_PANEL_ALPHA = 0.55f
private const val DELETE_PREVIEW_BG_ALPHA = 0.72f
private const val DELETE_PREVIEW_BORDER_ALPHA = 0.8f
private const val DELETE_DANGER_BORDER_ALPHA = 0.35f
private const val DELETE_WARNING_SUBTEXT_ALPHA = 0.88f

internal enum class ToolbarWidthTier { Narrow, Medium, Wide }

internal sealed interface FilePrompt {
    val directory: FileUiState

    data class Name(
        override val directory: FileUiState,
        val entry: DeviceFileEntry? = null,
        val folder: Boolean = false
    ) : FilePrompt

    data class Delete(override val directory: FileUiState, val entries: List<DeviceFileEntry>) : FilePrompt
}

/**
 * 渲染固定双行文件工具栏：第一行导航与路径栏常驻，第二行在常规操作与多选上下文间原位切换
 *
 * @param state 当前文件页面状态
 * @param widthTier 当前工作区宽度分级（窄/中/宽）
 * @param showFavoritesButton 侧栏折叠或隐藏时是否在工具栏展示收藏夹入口
 * @param editingPath 是否处于路径文本编辑态
 * @param onEditPath 切换路径编辑态回调
 * @param onPathFocus 路径输入框焦点状态回调
 * @param searchFocus 搜索框焦点请求器
 * @param searchValue 当前搜索框文本状态
 * @param onSearchChange 搜索文本变化回调
 * @param onSearchFocus 搜索框焦点状态回调
 * @param onEvent 普通 UI、导航、视图切换与收藏事件回调
 * @param onOperation 文件上传/下载/删除/重命名操作回调
 * @param onPreview 打开单文件独立预览回调
 * @param onPrompt 弹出新建/重命名/删除确认对话框回调
 * @param sidebarExpanded 侧栏当前是否展开
 * @param onToggleSidebar 侧栏展开切换回调，null 表示当前宽度无侧栏
 */
@Composable
internal fun FileHeader(
    state: FileUiState,
    widthTier: ToolbarWidthTier,
    showFavoritesButton: Boolean,
    editingPath: Boolean,
    onEditPath: (Boolean) -> Unit,
    onPathFocus: (Boolean) -> Unit,
    searchFocus: FocusRequester,
    searchValue: TextFieldValue,
    onSearchChange: (TextFieldValue) -> Unit,
    onSearchFocus: (Boolean) -> Unit,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPreview: (DeviceFileEntry) -> Unit,
    onPrompt: (FilePrompt) -> Unit,
    sidebarExpanded: Boolean = true,
    onToggleSidebar: (() -> Unit)? = null
) {
    val tokens = LocalDesktopTokens.current
    val showSelectionBar = state.hasSelection || state.isSelectionMode

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tokens.panel)
            .padding(horizontal = HEADER_HORIZONTAL_PADDING, vertical = HEADER_VERTICAL_PADDING),
        verticalArrangement = Arrangement.spacedBy(HEADER_ROW_GAP)
    ) {
        NavigationToolbarRow(
            state = state,
            editingPath = editingPath,
            sidebarExpanded = sidebarExpanded,
            onToggleSidebar = onToggleSidebar,
            onEditPath = onEditPath,
            onPathFocus = onPathFocus,
            onEvent = onEvent
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = TOOLBAR_CONTROL_SIZE),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HEADER_ROW_GAP)
        ) {
            if (showSelectionBar) {
                ContextSelectionBar(
                    state = state,
                    widthTier = widthTier,
                    onEvent = onEvent,
                    onOperation = onOperation,
                    onPreview = onPreview,
                    onPrompt = onPrompt,
                    modifier = Modifier.weight(1f)
                )
            } else {
                ActionToolbarRow(
                    state = state,
                    wide = widthTier != ToolbarWidthTier.Narrow,
                    showFavoritesButton = showFavoritesButton,
                    searchFocus = searchFocus,
                    searchValue = searchValue,
                    onSearchChange = onSearchChange,
                    onSearchFocus = onSearchFocus,
                    onEvent = onEvent,
                    onOperation = onOperation,
                    onPrompt = onPrompt,
                    modifier = Modifier.weight(1f)
                )
            }
            ToolbarVerticalRule()
            ViewModeSegmentedControl(
                viewMode = state.viewMode,
                onSelect = { onEvent(FileUiEvent.UI.SetViewMode(it)) }
            )
        }
    }
}

@Composable
private fun NavigationToolbarRow(
    state: FileUiState,
    editingPath: Boolean,
    sidebarExpanded: Boolean,
    onToggleSidebar: (() -> Unit)?,
    onEditPath: (Boolean) -> Unit,
    onPathFocus: (Boolean) -> Unit,
    onEvent: (FileUiEvent) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HEADER_ROW_GAP)
    ) {
        if (onToggleSidebar != null) {
            SidebarToggleButton(sidebarExpanded, onToggleSidebar)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HISTORY_BUTTON_GAP)
        ) {
            BackButton(state.canGoBack, onEvent)
            ForwardButton(state.canGoForward, onEvent)
        }
        UpButton(state.parentPath, onEvent)
        DirectoryPathBar(
            path = state.parentPath,
            editing = editingPath,
            onEdit = onEditPath,
            onFocus = onPathFocus,
            modifier = Modifier.weight(1f),
            privilegeBadge = if (!editingPath) {
                { PrivilegeBadge(state) }
            } else null,
            onCopy = { onEvent(FileUiEvent.UI.CopyPath(state.parentPath)) },
            onJump = { onEvent(FileUiEvent.Navigation.JumpToClipboardPath) },
            onNavigateSegment = { onEvent(FileUiEvent.Navigation.NavigateToPath(it)) },
            onNavigateOpen = { onEvent(FileUiEvent.Navigation.OpenPath(it)) }
        )
        if (state.privilegeMode == FilePrivilegeMode.Su && state.privilegeStatus?.canRestartAdbRoot == true) {
            ToolbarPrivilegeAction(
                label = uiString("file.root.switchAdbRoot"),
                busy = state.isSwitchingPrivilege,
                onClick = { onEvent(FileUiEvent.Privilege.RestartAdbRoot) }
            )
        }
    }
}

@Composable
private fun ActionToolbarRow(
    state: FileUiState,
    wide: Boolean,
    showFavoritesButton: Boolean,
    searchFocus: FocusRequester,
    searchValue: TextFieldValue,
    onSearchChange: (TextFieldValue) -> Unit,
    onSearchFocus: (Boolean) -> Unit,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPrompt: (FilePrompt) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HEADER_ROW_GAP)
    ) {
        ToolbarActions(state, showFavoritesButton, onEvent, onOperation, onPrompt)
        if (wide) {
            Spacer(Modifier.weight(1f))
        }
        SearchField(
            value = searchValue,
            focus = searchFocus,
            onFocus = onSearchFocus,
            onChange = onSearchChange,
            modifier = if (wide) Modifier.width(TOOLBAR_SEARCH_WIDTH) else Modifier.weight(1f)
        )
    }
}

@Composable
private fun ToolbarActions(
    state: FileUiState,
    showFavoritesButton: Boolean,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    val canModify = !state.isPermissionDenied && !state.isSwitchingPrivilege
    val disabledHint = resolveModifyDisabledHint(state)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HEADER_ROW_GAP)
    ) {
        ToolbarPrimaryUpload(
            enabled = canModify,
            disabledReason = disabledHint,
            onClick = { onOperation(FileUiEvent.FileOperation.Imported) }
        )
        NewFileMenu(
            state = state,
            enabled = canModify,
            disabledReason = disabledHint,
            onPrompt = onPrompt
        )
        HeaderIconButton(
            icon = Icons.Default.Refresh,
            label = uiString("file.refresh"),
            onClick = { onEvent(FileUiEvent.Navigation.Refresh) }
        )
        if (showFavoritesButton) {
            FavoritesMenu(state, onEvent)
        }
        SelectionModeButton(onClick = { onEvent(FileUiEvent.UI.ToggleSelectionMode) })
    }
}

@Composable
private fun ToolbarVerticalRule() {
    Box(
        Modifier
            .width(TOOLBAR_DIVIDER_WIDTH)
            .height(TOOLBAR_DIVIDER_HEIGHT)
            .background(LocalDesktopTokens.current.rule)
    )
}

@Composable
private fun ViewModeSegmentedControl(
    viewMode: FileViewMode,
    onSelect: (FileViewMode) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = Modifier.height(TOOLBAR_CONTROL_SIZE),
        shape = shape,
        color = tokens.controlFill,
        border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule)
    ) {
        Row(
            modifier = Modifier.padding(SEGMENT_INNER_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SEGMENT_INNER_PADDING)
        ) {
            ViewModeSegmentButton(
                icon = Icons.AutoMirrored.Outlined.ViewList,
                label = uiString("file.view.list"),
                active = viewMode == FileViewMode.List,
                onClick = { onSelect(FileViewMode.List) }
            )
            ViewModeSegmentButton(
                icon = Icons.Outlined.GridView,
                label = uiString("file.view.grid"),
                active = viewMode == FileViewMode.Grid,
                onClick = { onSelect(FileViewMode.Grid) }
            )
        }
    }
}

@Composable
private fun ViewModeSegmentButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val innerRadius = (tokens.controlRadius - 2.dp).coerceAtLeast(2.dp)
    val shape = RoundedCornerShape(innerRadius)
    val activeStateDesc = if (active) uiString("file.a11y.viewModeActive") else ""

    FileTooltip(label) {
        Box(
            modifier = Modifier
                .size(width = SEGMENT_ITEM_WIDTH, height = TOOLBAR_CONTROL_SIZE - SEGMENT_INNER_PADDING * 2)
                .clip(shape)
                .background(
                    when {
                        active -> tokens.accentSoft
                        hovered -> tokens.card
                        else -> Color.Transparent
                    }
                )
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick)
                .semantics {
                    contentDescription = label
                    stateDescription = activeStateDesc
                    semanticsSelected = active
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    active -> tokens.accent
                    hovered -> tokens.ink
                    else -> tokens.muted
                },
                modifier = Modifier.size(TOOLBAR_ICON_SIZE)
            )
        }
    }
}

@Composable
private fun SidebarToggleButton(expanded: Boolean, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    HeaderIconButton(
        icon = Icons.AutoMirrored.Outlined.ViewSidebar,
        label = uiString("file.sidebar.toggle"),
        tint = if (expanded) tokens.accent else null,
        onClick = onClick
    )
}

@Composable
private fun BackButton(enabled: Boolean, onEvent: (FileUiEvent) -> Unit) {
    HeaderIconButton(
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        label = uiString("file.history.back"),
        enabled = enabled,
        onClick = { onEvent(FileUiEvent.Navigation.GoBack) }
    )
}

@Composable
private fun ForwardButton(enabled: Boolean, onEvent: (FileUiEvent) -> Unit) {
    HeaderIconButton(
        icon = Icons.AutoMirrored.Filled.ArrowForward,
        label = uiString("file.history.forward"),
        enabled = enabled,
        onClick = { onEvent(FileUiEvent.Navigation.GoForward) }
    )
}

@Composable
private fun UpButton(parentPath: String, onEvent: (FileUiEvent) -> Unit) {
    HeaderIconButton(
        icon = Icons.Default.ArrowUpward,
        label = uiString("file.parentDirectory"),
        enabled = parentPath != "/",
        onClick = { onEvent(FileUiEvent.Navigation.NavigateToPath(parentDirectory(parentPath))) }
    )
}

@Composable
private fun resolveModifyDisabledHint(state: FileUiState): String? = when {
    state.isSwitchingPrivilege -> uiString("file.action.disabledSwitchingPrivilege")
    state.isPermissionDenied -> uiString("file.action.disabledNoPermission")
    else -> null
}

private fun formatActionTooltip(label: String, enabled: Boolean, disabledReason: String?): String =
    if (!enabled && !disabledReason.isNullOrBlank()) "$label · $disabledReason" else label

@Composable
private fun ToolbarPrimaryUpload(
    enabled: Boolean,
    disabledReason: String? = null,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val label = uiString("file.upload")
    val tooltip = formatActionTooltip(label, enabled, disabledReason)
    FileTooltip(tooltip) {
        Surface(
            modifier = Modifier
                .height(TOOLBAR_CONTROL_SIZE)
                .clip(shape)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else Modifier),
            shape = shape,
            color = if (enabled) tokens.accent else tokens.controlFill,
            contentColor = if (enabled) tokens.onAccent else tokens.muted.copy(alpha = DISABLED_ICON_ALPHA)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = TOOLBAR_BUTTON_HORIZONTAL_PADDING),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TOOLBAR_BUTTON_GAP)
            ) {
                Icon(Icons.Outlined.Upload, null, modifier = Modifier.size(TOOLBAR_LABEL_ICON_SIZE))
                Text(
                    text = label,
                    fontSize = TOOLBAR_LABEL_TEXT_SIZE,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun PrivilegeBadge(state: FileUiState) {
    val tokens = LocalDesktopTokens.current
    val (label, tint, bg) = when (state.privilegeMode) {
        FilePrivilegeMode.AdbRoot -> Triple(
            uiString("file.root.badge.adbRoot"),
            tokens.statusOnline,
            tokens.statusOnlineSoft
        )
        FilePrivilegeMode.Su -> Triple(
            state.activeSuFlavor?.displayName ?: "su",
            tokens.statusWarn,
            tokens.statusWarnSoft
        )
        FilePrivilegeMode.Shell -> {
            if (!state.isPermissionDenied) return
            Triple(
                uiString("file.root.badge.shell"),
                tokens.statusDanger,
                tokens.statusDangerSoft
            )
        }
    }
    Row(
        modifier = Modifier
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(RoundedCornerShape(50))
                .background(tint)
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun ToolbarPrivilegeAction(
    label: String,
    busy: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = Modifier
            .height(TOOLBAR_CONTROL_SIZE)
            .clip(shape)
            .then(if (!busy) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = tokens.controlFill,
        contentColor = if (busy) tokens.muted else tokens.ink,
        border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = tokens.accent
                )
            }
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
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
    privilegeBadge: (@Composable () -> Unit)? = null,
    onCopy: () -> Unit,
    onJump: () -> Unit,
    onNavigateSegment: (String) -> Unit,
    onNavigateOpen: (String) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val inputState = remember(path, editing) { TextFieldState(path, TextRange(path.length)) }
    val input = inputState.text.toString()
    val requester = remember { FocusRequester() }
    var hasFocused by remember(path, editing) { mutableStateOf(false) }
    val invalidPath = editing && !input.startsWith('/')
    val borderColor = when {
        invalidPath -> tokens.statusDanger
        editing -> tokens.accent
        else -> tokens.rule
    }
    val shape = RoundedCornerShape(tokens.controlRadius)
    val navigate = {
        if (!invalidPath) {
            onNavigateOpen(input)
            onEdit(false)
        }
    }

    Surface(
        modifier = modifier
            .height(TOOLBAR_CONTROL_SIZE)
            .then(if (editing) Modifier.registerFocusInput() else Modifier),
        shape = shape,
        color = tokens.card,
        border = BorderStroke(TOOLBAR_BORDER_WIDTH, borderColor)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editing) {
                val pathLabel = uiString("file.path")
                LaunchedEffect(Unit) { requester.requestFocus() }
                DisposableEffect(Unit) { onDispose { onFocus(false) } }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 10.dp, end = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (input.isEmpty()) {
                        Text(
                            text = pathLabel,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = tokens.muted,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        state = inputState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(requester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    hasFocused = true
                                } else if (hasFocused) {
                                    onEdit(false)
                                }
                                onFocus(focusState.isFocused)
                            }
                            .onPreviewKeyEvent {
                                when {
                                    it.type != KeyEventType.KeyDown -> false
                                    it.key == Key.Enter || it.key == Key.NumPadEnter -> {
                                        navigate(); true
                                    }
                                    it.key == Key.Escape -> {
                                        onEdit(false); true
                                    }
                                    else -> false
                                }
                            }
                            .registerFocusInput()
                            .semantics { contentDescription = pathLabel },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = tokens.ink
                        ),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        cursorBrush = SolidColor(tokens.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        onKeyboardAction = { navigate() }
                    )
                }
            } else {
                val segments = remember(path) { buildPathSegments(path) }
                val scrollState = rememberScrollState()
                LaunchedEffect(path) {
                    scrollState.scrollTo(scrollState.maxValue)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onEdit(true) }
                        )
                        .padding(start = 6.dp, end = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(scrollState),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        segments.forEachIndexed { index, (label, targetPath) ->
                            if (index > 0) {
                                Text(
                                    text = "›",
                                    fontSize = 12.sp,
                                    color = tokens.muted,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }
                            BreadcrumbSegmentChip(
                                label = label,
                                isLast = index == segments.lastIndex,
                                onClick = { onNavigateSegment(targetPath) }
                            )
                        }
                    }
                }
            }

            privilegeBadge?.invoke()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PathBarActionIcon(Icons.Outlined.ContentCopy, uiString("file.copyDirectoryPath"), onCopy)
                PathBarActionIcon(Icons.Outlined.ContentPaste, uiString("file.jumpToClipboard"), onJump)
                if (editing) {
                    PathBarActionIcon(Icons.Default.Close, uiString("button.cancel")) { onEdit(false) }
                } else {
                    PathBarActionIcon(Icons.Outlined.Edit, uiString("file.editPath")) { onEdit(true) }
                }
            }
        }
    }
}

private fun buildPathSegments(path: String): List<Pair<String, String>> {
    val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
    val result = mutableListOf("/" to "/")
    var current = ""
    for (part in parts) {
        current = "$current/$part"
        result += part to current
    }
    return result
}

@Composable
private fun BreadcrumbSegmentChip(
    label: String,
    isLast: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (hovered) tokens.controlFill else Color.Transparent)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (isLast) FontWeight.Medium else FontWeight.Normal,
            color = if (isLast || hovered) tokens.ink else tokens.muted,
            maxLines = 1
        )
    }
}

@Composable
private fun PathBarActionIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(3.dp)
    FileTooltip(label) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(shape)
                .background(if (hovered) tokens.controlFill else Color.Transparent)
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (hovered) tokens.ink else tokens.muted,
                modifier = Modifier.size(14.dp)
            )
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
    val tooltip = uiString("file.search")
    val placeholder = uiString("file.search.placeholder")
    FileTooltip(tooltip, modifier) {
        WorkspaceSearch(
            value = value,
            onValueChange = onChange,
            placeholder = placeholder,
            modifier = Modifier.fillMaxWidth(),
            focusRequester = focus,
            onFocusChanged = onFocus
        )
    }
}

@Composable
private fun NewFileMenu(
    state: FileUiState,
    enabled: Boolean,
    disabledReason: String? = null,
    onPrompt: (FilePrompt) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ToolbarPillButton(
            icon = Icons.Default.Add,
            label = uiString("file.new.short"),
            enabled = enabled,
            disabledReason = disabledReason,
            onClick = { expanded = true }
        )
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
private fun SelectionModeButton(onClick: () -> Unit) {
    ToolbarPillButton(
        icon = Icons.Outlined.Checklist,
        label = uiString("file.selection.mode"),
        onClick = onClick
    )
}

@Composable
private fun ToolbarPillButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    disabledReason: String? = null,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val contentTint = if (enabled) tokens.ink else tokens.muted.copy(alpha = DISABLED_ICON_ALPHA)
    val tooltip = formatActionTooltip(label, enabled, disabledReason)

    FileTooltip(tooltip) {
        Surface(
            modifier = Modifier
                .height(TOOLBAR_CONTROL_SIZE)
                .clip(shape)
                .hoverable(interactionSource)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else Modifier)
                .semantics { contentDescription = label },
            shape = shape,
            color = if (hovered && enabled) tokens.card else tokens.controlFill,
            contentColor = contentTint,
            border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = TOOLBAR_BUTTON_HORIZONTAL_PADDING),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TOOLBAR_BUTTON_GAP)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(TOOLBAR_LABEL_ICON_SIZE),
                    tint = contentTint
                )
                Text(
                    text = label,
                    fontSize = TOOLBAR_LABEL_TEXT_SIZE,
                    fontWeight = FontWeight.Medium,
                    color = contentTint,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FavoritesMenu(state: FileUiState, onEvent: (FileUiEvent) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        HeaderIconButton(
            icon = Icons.Default.StarBorder,
            label = uiString("favorites.title"),
            onClick = {
                onEvent(FileUiEvent.Favorites.RefreshFavorites)
                expanded = true
            }
        )
        DropdownMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(max = 360.dp)) {
            if (state.favorites.isEmpty()) {
                DropdownMenuItem(text = { Text(uiString("favorites.empty")) }, enabled = false, onClick = {})
            }
            for (path in state.favorites) {
                DropdownMenuItem(
                    text = { Text(path, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        IconButton(onClick = {
                            onEvent(FileUiEvent.Favorites.ToggleFavorite(path))
                        }) {
                            Icon(Icons.Default.Close, uiString("favorites.cancel"), modifier = Modifier.size(16.dp))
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

private data class SelectionBarModel(
    val selectedEntries: List<DeviceFileEntry>,
    val counts: FileSelectionCounts,
    val singleEntry: DeviceFileEntry?,
    val allFavorites: Boolean,
    val canPreview: Boolean,
    val canRename: Boolean,
    val canDelete: Boolean
)

private fun buildSelectionBarModel(state: FileUiState): SelectionBarModel {
    val selectedEntries = state.children.filter { it.absolutePath in state.selectedFilePaths }
    val counts = FileSelectionLogic.summarizeEntries(selectedEntries)
    val singleEntry = selectedEntries.singleOrNull()
    val canModify = !state.isPermissionDenied && !state.isSwitchingPrivilege
    return SelectionBarModel(
        selectedEntries = selectedEntries,
        counts = counts,
        singleEntry = singleEntry,
        allFavorites = selectedEntries.isNotEmpty() && selectedEntries.all { it.absolutePath in state.favorites },
        canPreview = singleEntry != null && !singleEntry.isDirectory,
        canRename = singleEntry != null && canModify,
        canDelete = selectedEntries.isNotEmpty() && canModify
    )
}

@Composable
private fun ContextSelectionBar(
    state: FileUiState,
    widthTier: ToolbarWidthTier,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPreview: (DeviceFileEntry) -> Unit,
    onPrompt: (FilePrompt) -> Unit,
    modifier: Modifier = Modifier
) {
    val model = remember(
        state.children,
        state.selectedFilePaths,
        state.favorites,
        state.isPermissionDenied,
        state.isSwitchingPrivilege
    ) { buildSelectionBarModel(state) }
    val showBreakdown = widthTier != ToolbarWidthTier.Narrow && model.counts.totalCount > 0

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SELECTION_BAR_ITEM_GAP)
    ) {
        HeaderIconButton(
            icon = Icons.Default.Close,
            label = uiString("file.selection.cancel"),
            onClick = { onEvent(FileUiEvent.UI.ClearSelection) }
        )
        SelectionSummaryHeader(
            totalCount = model.counts.totalCount,
            breakdownText = if (showBreakdown) formatSelectionBreakdown(model.counts) else null,
            modifier = Modifier.weight(1f)
        )
        if (widthTier == ToolbarWidthTier.Narrow) {
            SelectionNarrowActions(state, model, onEvent, onOperation, onPreview, onPrompt)
        } else {
            SelectionExpandedActions(
                state = state,
                model = model,
                showSecondaryLabels = widthTier == ToolbarWidthTier.Wide,
                onEvent = onEvent,
                onOperation = onOperation,
                onPreview = onPreview,
                onPrompt = onPrompt
            )
        }
    }
}

@Composable
private fun SelectionNarrowActions(
    state: FileUiState,
    model: SelectionBarModel,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPreview: (DeviceFileEntry) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val deleteTint = if (model.canDelete) tokens.statusDanger else tokens.muted.copy(alpha = DISABLED_ICON_ALPHA)
    val disabledHint = resolveModifyDisabledHint(state)
    SelectionPrimaryDownloadButton(
        enabled = model.selectedEntries.isNotEmpty(),
        onClick = { onOperation(FileUiEvent.FileOperation.DownloadFiles(model.selectedEntries)) }
    )
    if (model.selectedEntries.isNotEmpty()) {
        SelectionActionButton(
            icon = Icons.Outlined.DeleteOutline,
            label = uiString("file.delete"),
            showLabel = false,
            enabled = model.canDelete,
            disabledReason = disabledHint,
            tint = deleteTint,
            onClick = { onPrompt(FilePrompt.Delete(state, model.selectedEntries)) }
        )
    }
    SelectionOverflowMenu(
        state = state,
        model = model,
        onEvent = onEvent,
        onPreview = onPreview,
        onPrompt = onPrompt
    )
}

@Composable
private fun SelectionExpandedActions(
    state: FileUiState,
    model: SelectionBarModel,
    showSecondaryLabels: Boolean,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPreview: (DeviceFileEntry) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val favoriteTint = if (model.allFavorites && model.selectedEntries.isNotEmpty()) tokens.fileIcons.favorite else null
    val deleteTint = if (model.canDelete) tokens.statusDanger else tokens.muted.copy(alpha = DISABLED_ICON_ALPHA)
    val disabledHint = resolveModifyDisabledHint(state)

    SelectionActionButton(
        icon = Icons.Outlined.SelectAll,
        label = uiString("file.selectAll"),
        showLabel = showSecondaryLabels,
        enabled = state.children.isNotEmpty(),
        onClick = { onEvent(FileUiEvent.UI.SelectAllFiles) }
    )
    SelectionPrimaryDownloadButton(
        enabled = model.selectedEntries.isNotEmpty(),
        onClick = { onOperation(FileUiEvent.FileOperation.DownloadFiles(model.selectedEntries)) }
    )
    if (model.singleEntry != null) {
        SelectionActionButton(
            icon = Icons.Outlined.Visibility,
            label = uiString("file.preview"),
            showLabel = showSecondaryLabels,
            enabled = model.canPreview,
            onClick = { onPreview(model.singleEntry) }
        )
        SelectionActionButton(
            icon = Icons.Outlined.Edit,
            label = uiString("file.rename"),
            showLabel = showSecondaryLabels,
            enabled = model.canRename,
            disabledReason = disabledHint,
            onClick = { onPrompt(FilePrompt.Name(state, model.singleEntry)) }
        )
    }
    SelectionActionButton(
        icon = if (model.allFavorites) Icons.Filled.Star else Icons.Default.StarBorder,
        label = uiString(if (model.allFavorites) "favorites.cancel" else "favorites.add"),
        showLabel = showSecondaryLabels,
        enabled = model.selectedEntries.isNotEmpty(),
        tint = favoriteTint,
        onClick = {
            onEvent(
                FileUiEvent.Favorites.SetFavorites(
                    model.selectedEntries.map { it.absolutePath }.toSet(),
                    !model.allFavorites
                )
            )
        }
    )
    if (model.selectedEntries.isNotEmpty()) {
        SelectionActionButton(
            icon = Icons.Outlined.DeleteOutline,
            label = uiString("file.delete"),
            showLabel = showSecondaryLabels,
            enabled = model.canDelete,
            disabledReason = disabledHint,
            tint = deleteTint,
            onClick = { onPrompt(FilePrompt.Delete(state, model.selectedEntries)) }
        )
    }
}

@Composable
private fun SelectionSummaryHeader(
    totalCount: Int,
    breakdownText: String?,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = uiString("file.selection.count", totalCount),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (breakdownText != null) {
            Text(
                text = breakdownText,
                fontSize = 11.5.sp,
                color = tokens.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun formatSelectionBreakdown(counts: FileSelectionCounts): String = when {
    counts.fileCount > 0 && counts.folderCount > 0 ->
        uiString("file.selection.summary.mixed", counts.fileCount, counts.folderCount)
    counts.folderCount > 0 ->
        uiString("file.selection.summary.folders", counts.folderCount)
    else ->
        uiString("file.selection.summary.files", counts.fileCount)
}

@Composable
private fun SelectionPrimaryDownloadButton(enabled: Boolean, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val label = uiString("file.download.short")
    val tooltip = uiString("file.download")
    FileTooltip(tooltip) {
        Surface(
            modifier = Modifier
                .height(TOOLBAR_CONTROL_SIZE)
                .clip(shape)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else Modifier)
                .semantics { contentDescription = tooltip },
            shape = shape,
            color = if (enabled) tokens.accent else tokens.controlFill,
            contentColor = if (enabled) tokens.onAccent else tokens.muted.copy(alpha = DISABLED_ICON_ALPHA)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = TOOLBAR_BUTTON_HORIZONTAL_PADDING),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TOOLBAR_BUTTON_GAP)
            ) {
                Icon(Icons.Outlined.Download, null, modifier = Modifier.size(TOOLBAR_LABEL_ICON_SIZE))
                Text(
                    text = label,
                    fontSize = TOOLBAR_LABEL_TEXT_SIZE,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SelectionOverflowMenu(
    state: FileUiState,
    model: SelectionBarModel,
    onEvent: (FileUiEvent) -> Unit,
    onPreview: (DeviceFileEntry) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val dismiss = { expanded = false }

    Box {
        HeaderIconButton(
            icon = Icons.Default.MoreHoriz,
            label = uiString("action.more"),
            onClick = { expanded = true }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = dismiss) {
            DropdownMenuItem(
                text = { Text(uiString("file.selectAll")) },
                leadingIcon = { Icon(Icons.Outlined.SelectAll, null, modifier = Modifier.size(TOOLBAR_ICON_SIZE)) },
                enabled = state.children.isNotEmpty(),
                onClick = { dismiss(); onEvent(FileUiEvent.UI.SelectAllFiles) }
            )
            DropdownMenuItem(
                text = { Text(uiString(if (model.allFavorites) "favorites.cancel" else "favorites.add")) },
                leadingIcon = {
                    Icon(
                        if (model.allFavorites) Icons.Filled.Star else Icons.Default.StarBorder,
                        null,
                        modifier = Modifier.size(TOOLBAR_ICON_SIZE)
                    )
                },
                enabled = model.selectedEntries.isNotEmpty(),
                onClick = {
                    dismiss()
                    onEvent(
                        FileUiEvent.Favorites.SetFavorites(
                            model.selectedEntries.map { it.absolutePath }.toSet(),
                            !model.allFavorites
                        )
                    )
                }
            )
            DropdownMenuItem(
                text = { Text(uiString("file.preview")) },
                leadingIcon = { Icon(Icons.Outlined.Visibility, null, modifier = Modifier.size(TOOLBAR_ICON_SIZE)) },
                enabled = model.canPreview,
                onClick = { dismiss(); model.singleEntry?.let(onPreview) }
            )
            DropdownMenuItem(
                text = { Text(uiString("file.rename")) },
                leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(TOOLBAR_ICON_SIZE)) },
                enabled = model.canRename,
                onClick = { dismiss(); model.singleEntry?.let { onPrompt(FilePrompt.Name(state, it)) } }
            )
            DropdownMenuItem(
                text = { Text(uiString("file.copyPath")) },
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(TOOLBAR_ICON_SIZE)) },
                enabled = model.singleEntry != null,
                onClick = { dismiss(); model.singleEntry?.let { onEvent(FileUiEvent.UI.CopyPath(it.absolutePath)) } }
            )
        }
    }
}

@Composable
private fun SelectionActionButton(
    icon: ImageVector,
    label: String,
    showLabel: Boolean,
    enabled: Boolean,
    disabledReason: String? = null,
    tint: Color? = null,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val resolvedTint = resolveControlTint(tint, enabled, tokens.ink, tokens.muted)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val sizeModifier = if (showLabel) Modifier.height(TOOLBAR_CONTROL_SIZE) else Modifier.size(TOOLBAR_CONTROL_SIZE)
    val horizontalPad = if (showLabel) TOOLBAR_BUTTON_HORIZONTAL_PADDING else 0.dp
    val tooltip = formatActionTooltip(label, enabled, disabledReason)

    FileTooltip(tooltip) {
        Surface(
            modifier = sizeModifier
                .clip(shape)
                .hoverable(interactionSource)
                .clickableWhenEnabled(enabled, onClick)
                .semantics { contentDescription = label },
            shape = shape,
            color = resolveControlBackground(hovered, enabled, tokens.card, tokens.controlFill),
            border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = horizontalPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(icon, label, modifier = Modifier.size(TOOLBAR_LABEL_ICON_SIZE), tint = resolvedTint)
                if (showLabel) {
                    Spacer(Modifier.width(TOOLBAR_BUTTON_GAP))
                    Text(
                        text = label,
                        fontSize = TOOLBAR_LABEL_TEXT_SIZE,
                        fontWeight = FontWeight.Medium,
                        color = resolvedTint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun Modifier.clickableWhenEnabled(enabled: Boolean, onClick: () -> Unit): Modifier =
    if (enabled) pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else this

private fun resolveControlTint(
    explicitTint: Color?,
    enabled: Boolean,
    activeColor: Color,
    mutedColor: Color
): Color = explicitTint ?: if (enabled) activeColor else mutedColor.copy(alpha = DISABLED_ICON_ALPHA)

private fun resolveControlBackground(
    hovered: Boolean,
    enabled: Boolean,
    hoverColor: Color,
    idleColor: Color
): Color = if (hovered && enabled) hoverColor else idleColor

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val iconColor = tint ?: if (enabled) {
        if (hovered) tokens.ink else tokens.muted
    } else {
        tokens.muted.copy(alpha = DISABLED_ICON_ALPHA)
    }

    FileTooltip(label) {
        Surface(
            modifier = Modifier
                .size(TOOLBAR_CONTROL_SIZE)
                .clip(shape)
                .hoverable(interactionSource)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else Modifier)
                .semantics { contentDescription = label },
            shape = shape,
            color = if (hovered && enabled) tokens.card else tokens.controlFill,
            border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule)
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, label, modifier = Modifier.size(TOOLBAR_ICON_SIZE), tint = iconColor)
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
        is FilePrompt.Name -> NamePromptDialog(prompt, onDismiss, onConfirm)
        is FilePrompt.Delete -> DeletePromptDialog(prompt, onDismiss, onConfirm)
    }
}

@Composable
private fun NamePromptDialog(
    prompt: FilePrompt.Name,
    onDismiss: () -> Unit,
    onConfirm: (FileUiEvent.FileOperation) -> Unit
) {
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
            ProvideFocusDismissRoot(Modifier.fillMaxWidth()) {
                DesktopTextInput(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = uiString("file.column.name"),
                    focusRequester = focus,
                    isError = name.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown &&
                                (it.key == Key.Enter || it.key == Key.NumPadEnter)
                            ) {
                                submit()
                                true
                            } else {
                                false
                            }
                        }
                )
            }
        },
        confirmButton = { TextButton(onClick = submit, enabled = valid) { Text(uiString("button.confirm")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(uiString("button.cancel")) } }
    )
}

@Composable
private fun DeletePromptDialog(
    prompt: FilePrompt.Delete,
    onDismiss: () -> Unit,
    onConfirm: (FileUiEvent.FileOperation) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val counts = remember(prompt.entries) { FileSelectionLogic.summarizeEntries(prompt.entries) }
    val breakdownText = formatDeleteBreakdown(counts)
    val cardShape = RoundedCornerShape(tokens.controlRadius)
    val shadow = if (tokens.isDark) DELETE_DIALOG_DARK_SHADOW else DELETE_DIALOG_LIGHT_SHADOW

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(min = DELETE_DIALOG_MIN_WIDTH, max = DELETE_DIALOG_MAX_WIDTH)
                .fillMaxWidth(),
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule),
            shadowElevation = shadow
        ) {
            Column(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = DELETE_DIALOG_BODY_H_PADDING,
                            vertical = DELETE_DIALOG_BODY_V_PADDING
                        ),
                    verticalArrangement = Arrangement.spacedBy(DELETE_DIALOG_BODY_GAP)
                ) {
                    DeleteDialogHeader(
                        entryCount = prompt.entries.size,
                        deviceSerial = prompt.directory.device?.serialNumber.orEmpty(),
                        parentPath = prompt.directory.parentPath
                    )
                    Text(
                        text = breakdownText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.ink
                    )
                    DeleteEntryPreviewList(entries = prompt.entries, shape = cardShape)
                    DeleteWarningBanner(shape = cardShape)
                }
                HorizontalDivider(thickness = TOOLBAR_BORDER_WIDTH, color = tokens.rule)
                DeleteDialogFooter(
                    onDismiss = onDismiss,
                    onConfirm = { onConfirm(FileUiEvent.FileOperation.DeleteFiles(prompt.entries)) }
                )
            }
        }
    }
}

@Composable
private fun DeleteDialogHeader(
    entryCount: Int,
    deviceSerial: String,
    parentPath: String
) {
    val tokens = LocalDesktopTokens.current
    val badgeShape = RoundedCornerShape(tokens.controlRadius)
    val location = if (deviceSerial.isBlank()) parentPath else "$deviceSerial · $parentPath"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(DELETE_DIALOG_HEADER_BADGE_SIZE)
                .clip(badgeShape)
                .background(tokens.statusDangerSoft)
                .border(
                    TOOLBAR_BORDER_WIDTH,
                    tokens.statusDanger.copy(alpha = DELETE_DANGER_BORDER_ALPHA),
                    badgeShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = tokens.statusDanger,
                modifier = Modifier.size(DELETE_DIALOG_HEADER_ICON_SIZE)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = uiString("file.confirmDelete", entryCount),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink
            )
            Text(
                text = location,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                color = tokens.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeleteDialogFooter(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val buttonShape = RoundedCornerShape(tokens.controlRadius)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(tokens.panel.copy(alpha = DELETE_FOOTER_PANEL_ALPHA))
            .padding(
                horizontal = DELETE_DIALOG_FOOTER_H_PADDING,
                vertical = DELETE_DIALOG_FOOTER_V_PADDING
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier
                .height(DELETE_DIALOG_BUTTON_HEIGHT)
                .pointerHoverIcon(PointerIcon.Hand),
            contentPadding = PaddingValues(horizontal = 14.dp),
            shape = buttonShape,
            border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.ink)
        ) {
            Text(
                text = uiString("button.cancel"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Button(
            onClick = onConfirm,
            modifier = Modifier
                .height(DELETE_DIALOG_BUTTON_HEIGHT)
                .pointerHoverIcon(PointerIcon.Hand),
            contentPadding = PaddingValues(horizontal = 18.dp),
            shape = buttonShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.statusDanger,
                contentColor = Color.White
            )
        ) {
            Text(
                text = uiString("file.delete"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun formatDeleteBreakdown(counts: FileSelectionCounts): String = when {
    counts.fileCount > 0 && counts.folderCount > 0 ->
        uiString("file.delete.breakdown.mixed", counts.fileCount, counts.folderCount)
    counts.folderCount > 0 ->
        uiString("file.delete.breakdown.folders", counts.folderCount)
    else ->
        uiString("file.delete.breakdown.files", counts.fileCount)
}

@Composable
private fun DeleteEntryPreviewList(entries: List<DeviceFileEntry>, shape: RoundedCornerShape) {
    val tokens = LocalDesktopTokens.current
    val previewEntries = remember(entries) { entries.take(MAX_DELETE_PREVIEW_ITEMS) }
    val horizontalScrollState = rememberScrollState()
    val needsHorizontalScroll = horizontalScrollState.maxValue > 0

    Surface(
        shape = shape,
        color = tokens.panel.copy(alpha = DELETE_PREVIEW_BG_ALPHA),
        border = BorderStroke(TOOLBAR_BORDER_WIDTH, tokens.rule.copy(alpha = DELETE_PREVIEW_BORDER_ALPHA))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(horizontalScrollState)
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 10.dp,
                            bottom = if (needsHorizontalScroll) 10.dp + DELETE_PREVIEW_SCROLLBAR_BOTTOM_PAD else 10.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (entry in previewEntries) {
                        DeleteEntryPreviewRow(entry)
                    }
                }
                if (needsHorizontalScroll) {
                    HorizontalScrollbar(
                        adapter = rememberScrollbarAdapter(horizontalScrollState),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = DELETE_PREVIEW_SCROLLBAR_INSET)
                    )
                }
            }
            if (entries.size > MAX_DELETE_PREVIEW_ITEMS) {
                Text(
                    text = uiString("file.delete.moreItems", entries.size),
                    fontSize = 11.5.sp,
                    color = tokens.muted,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun DeleteEntryPreviewRow(entry: DeviceFileEntry) {
    val tokens = LocalDesktopTokens.current
    val (iconVector, iconTint) = fileSemanticIcon(entry, tokens)
    val displayName = if (entry.isDirectory) "${entry.name}/" else entry.name
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = iconVector,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(DELETE_PREVIEW_ICON_SIZE)
        )
        Text(
            text = displayName,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = tokens.ink,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun DeleteWarningBanner(shape: RoundedCornerShape) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = shape,
        color = tokens.statusDangerSoft,
        border = BorderStroke(
            TOOLBAR_BORDER_WIDTH,
            tokens.statusDanger.copy(alpha = DELETE_DANGER_BORDER_ALPHA)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = tokens.statusDanger,
                modifier = Modifier.padding(top = 1.dp).size(TOOLBAR_ICON_SIZE)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = uiString("file.deletePermanent"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.statusDanger
                )
                Text(
                    text = uiString("file.delete.irreversible"),
                    fontSize = 11.5.sp,
                    color = tokens.statusDanger.copy(alpha = DELETE_WARNING_SUBTEXT_ALPHA)
                )
            }
        }
    }
}
