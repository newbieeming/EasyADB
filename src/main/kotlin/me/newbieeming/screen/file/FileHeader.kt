package me.newbieeming.screen.file

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Upload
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    onPrompt: (FilePrompt) -> Unit,
    sidebarExpanded: Boolean = true,
    onToggleSidebar: (() -> Unit)? = null
) {
    val tokens = LocalDesktopTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tokens.panel)
            .padding(horizontal = HEADER_HORIZONTAL_PADDING, vertical = HEADER_VERTICAL_PADDING),
        verticalArrangement = Arrangement.spacedBy(HEADER_ROW_GAP)
    ) {
        if (state.isSelectionMode) {
            SelectionToolbar(state, expandedToolbar, onEvent, onOperation, onPrompt)
        }
        if (!state.isSelectionMode) {
            NavigationToolbarRow(
                state = state,
                editingPath = editingPath,
                sidebarExpanded = sidebarExpanded,
                onToggleSidebar = onToggleSidebar,
                onEditPath = onEditPath,
                onPathFocus = onPathFocus,
                onEvent = onEvent
            )
            ActionToolbarRow(
                state = state,
                wide = wide,
                showFavoritesButton = showFavoritesButton,
                searchFocus = searchFocus,
                searchValue = searchValue,
                onSearchChange = onSearchChange,
                onSearchFocus = onSearchFocus,
                onEvent = onEvent,
                onOperation = onOperation,
                onPrompt = onPrompt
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
    onPrompt: (FilePrompt) -> Unit
) {
    val tokens = LocalDesktopTokens.current

    Row(
        modifier = Modifier.fillMaxWidth(),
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
        Box(
            Modifier
                .width(TOOLBAR_DIVIDER_WIDTH)
                .height(TOOLBAR_DIVIDER_HEIGHT)
                .background(tokens.rule)
        )
        DeleteVisibleButton(state, onPrompt)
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HEADER_ROW_GAP)
    ) {
        ToolbarPrimaryUpload(onClick = { onOperation(FileUiEvent.FileOperation.Imported) })
        NewFileMenu(state, onPrompt)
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
private fun DeleteVisibleButton(state: FileUiState, onPrompt: (FilePrompt) -> Unit) {
    val tokens = LocalDesktopTokens.current
    val enabled = state.children.isNotEmpty() && !state.isLoading
    val label = uiString(if (state.filterStr.isBlank()) "file.deleteVisible" else "file.deleteFiltered")
    HeaderIconButton(
        icon = Icons.Outlined.DeleteOutline,
        label = label,
        enabled = enabled,
        tint = if (enabled) tokens.statusDanger else tokens.muted.copy(alpha = 0.4f),
        onClick = { onPrompt(FilePrompt.Delete(state, state.children)) }
    )
}

@Composable
private fun ToolbarPrimaryUpload(onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val label = uiString("file.upload")
    FileTooltip(label) {
        Surface(
            modifier = Modifier
                .height(TOOLBAR_CONTROL_SIZE)
                .clip(shape)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick),
            shape = shape,
            color = tokens.accent,
            contentColor = tokens.onAccent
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
        border = BorderStroke(1.dp, tokens.rule)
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
private fun NewFileMenu(state: FileUiState, onPrompt: (FilePrompt) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ToolbarPillButton(
            icon = Icons.Default.Add,
            label = uiString("file.new.short"),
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
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    FileTooltip(label) {
        Surface(
            modifier = Modifier
                .height(TOOLBAR_CONTROL_SIZE)
                .clip(shape)
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
            shape = shape,
            color = if (hovered) tokens.card else tokens.controlFill,
            contentColor = tokens.ink,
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
                    tint = tokens.ink
                )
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

@Composable
private fun SelectionToolbar(
    state: FileUiState,
    expanded: Boolean,
    onEvent: (FileUiEvent) -> Unit,
    onOperation: (FileUiEvent.FileOperation) -> Unit,
    onPrompt: (FilePrompt) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val files = state.children.filter { it.absolutePath in state.selectedFilePaths }
    val allFavorites = files.isNotEmpty() && files.all { it.absolutePath in state.favorites }

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        HeaderIconButton(
            icon = Icons.Default.Close,
            label = uiString("file.selection.cancel"),
            onClick = { onEvent(FileUiEvent.UI.ToggleSelectionMode) }
        )
        Text(
            text = uiString("file.selection.count", files.size),
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        SelectionActionButton(
            icon = Icons.Outlined.SelectAll,
            label = uiString("file.selectAll"),
            showLabel = true,
            enabled = state.children.isNotEmpty(),
            onClick = { onEvent(FileUiEvent.UI.SelectAllFiles) }
        )
        SelectionActionButton(
            icon = Icons.Outlined.Download,
            label = uiString("file.download"),
            showLabel = expanded,
            enabled = files.isNotEmpty(),
            onClick = { onOperation(FileUiEvent.FileOperation.DownloadFiles(files)) }
        )
        SelectionActionButton(
            icon = if (allFavorites) Icons.Filled.Star else Icons.Default.StarBorder,
            label = uiString(if (allFavorites) "favorites.cancel" else "favorites.add"),
            showLabel = expanded,
            enabled = files.isNotEmpty(),
            tint = if (allFavorites && files.isNotEmpty()) tokens.fileIcons.favorite else null,
            onClick = {
                onEvent(FileUiEvent.Favorites.SetFavorites(files.map { it.absolutePath }.toSet(), !allFavorites))
            }
        )
        SelectionActionButton(
            icon = Icons.Outlined.DeleteOutline,
            label = uiString("file.delete"),
            showLabel = expanded,
            enabled = files.isNotEmpty(),
            tint = if (files.isNotEmpty()) tokens.statusDanger else tokens.muted.copy(alpha = 0.4f),
            onClick = { onPrompt(FilePrompt.Delete(state, files)) }
        )
    }
}

@Composable
private fun SelectionActionButton(
    icon: ImageVector,
    label: String,
    showLabel: Boolean,
    enabled: Boolean,
    tint: Color? = null,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    val resolvedTint = tint ?: if (enabled) tokens.ink else tokens.muted.copy(alpha = 0.4f)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    FileTooltip(label) {
        Surface(
            modifier = Modifier
                .height(32.dp)
                .then(if (showLabel) Modifier else Modifier.width(32.dp))
                .clip(shape)
                .hoverable(interactionSource)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else Modifier)
                .semantics { contentDescription = label },
            shape = shape,
            color = if (hovered && enabled) tokens.card else tokens.controlFill,
            border = BorderStroke(1.dp, tokens.rule)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (showLabel) 10.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(icon, label, modifier = Modifier.size(15.dp), tint = resolvedTint)
                if (showLabel) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = resolvedTint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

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
        tokens.muted.copy(alpha = 0.4f)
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
