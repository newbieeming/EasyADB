package me.newbieeming.screen.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.LocalWindowActive
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.WorkspaceEmpty
import me.newbieeming.component.WorkspaceSearch
import me.newbieeming.component.registerFocusInput
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import org.jetbrains.skiko.hostOs

private val COL_TIME_WIDTH = 136.dp
private val COL_PID_WIDTH = 56.dp
private val COL_LEVEL_WIDTH = 38.dp
private val COL_TAG_WIDTH = 132.dp

@Composable
internal fun LogcatTab(onOpenSettings: () -> Unit = {}, viewModel: LogcatViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val tokens = LocalDesktopTokens.current

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        viewModel.clearMessage()
    }

    val windowActive = LocalWindowActive.current
    DisposableEffect(viewModel, windowActive) {
        viewModel.setVisible(windowActive)
        onDispose { viewModel.setVisible(false) }
    }

    if (state.device == null || state.device !== activeDevice) {
        EmptyScreen(onOpenSettings = onOpenSettings)
        return
    }

    val parsedFilter = remember(state.query) { LogcatFilter.parse(state.query) }
    val filtered = remember(state.entries, state.minLevel, parsedFilter, state.pidToPackage) {
        if (state.minLevel == LogLevel.Verbose && state.query.isBlank()) {
            state.entries
        } else {
            state.entries.filter { entry ->
                parsedFilter.matches(entry, state.minLevel, state.pidToPackage)
            }
        }
    }
    var searchFocused by remember { mutableStateOf(false) }
    val knownPackages = remember(searchFocused, state.pidToPackage) {
        if (!searchFocused) emptyList()
        else state.pidToPackage.values.asSequence().filter { '.' in it }.distinct().sorted().toList()
    }
    val knownTags = remember(searchFocused, state.entries) {
        if (!searchFocused) emptyList()
        else state.entries.asSequence().map { it.tag }.filter { it.isNotBlank() }.distinct().take(40).toList()
    }
    val suggestions = remember(searchFocused, state.query, knownPackages, knownTags) {
        if (!searchFocused) emptyList()
        else logcatSuggestions(state.query, knownPackages, knownTags)
    }
    var searchSelection by remember { mutableStateOf(TextRange(state.query.length)) }
    val searchFieldValue = remember(state.query, searchSelection) {
        val len = state.query.length
        TextFieldValue(
            text = state.query,
            selection = TextRange(
                searchSelection.start.coerceIn(0, len),
                searchSelection.end.coerceIn(0, len)
            )
        )
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var findOpen by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    val findOptions = remember(findQuery, state.findMatchCase, state.findRegex, state.findWholeWord) {
        LogcatFindOptions(
            query = findQuery,
            matchCase = state.findMatchCase,
            regex = state.findRegex,
            wholeWord = state.findWholeWord
        )
    }
    val findRegex = remember(findOpen, findOptions) { if (findOpen) buildFindRegex(findOptions) else null }
    val matchedIndices = remember(filtered, findRegex) { findMatchingEntryIndices(filtered, findRegex) }
    var activeMatchPos by remember { mutableStateOf(0) }
    val findFocusRequester = remember { FocusRequester() }

    LaunchedEffect(findOpen) {
        if (findOpen) findFocusRequester.requestFocus()
    }

    LaunchedEffect(matchedIndices) {
        activeMatchPos = if (matchedIndices.isEmpty()) 0 else activeMatchPos.coerceIn(0, matchedIndices.lastIndex)
    }

    val jumpToMatch: (Int) -> Unit = { pos ->
        if (matchedIndices.isNotEmpty()) {
            val wrapped = ((pos % matchedIndices.size) + matchedIndices.size) % matchedIndices.size
            activeMatchPos = wrapped
            scope.launch { listState.scrollToItem(matchedIndices[wrapped]) }
        }
    }

    val lastEntryId = filtered.lastOrNull()?.id
    LaunchedEffect(lastEntryId, state.autoScroll, state.paused) {
        if (state.autoScroll && !state.paused && filtered.isNotEmpty()) {
            listState.scrollToItem(filtered.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.canvas)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val primaryMod = if (hostOs.isMacOS) event.isMetaPressed else event.isCtrlPressed
                    when {
                        primaryMod && event.key == Key.F -> {
                            findOpen = true
                            true
                        }
                        event.key == Key.Escape && findOpen -> {
                            findOpen = false
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
    ) {
        // Row 1: Search + Level Segmented Bar + Compact Action Icons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.panel)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.weight(1f).widthIn(min = 180.dp)) {
                WorkspaceSearch(
                    value = searchFieldValue,
                    onValueChange = { fieldValue ->
                        searchSelection = fieldValue.selection
                        viewModel.setQuery(fieldValue.text)
                    },
                    placeholder = uiString("logcat.search"),
                    modifier = Modifier.fillMaxWidth(),
                    onFocusChanged = { searchFocused = it }
                )
                DropdownMenu(
                    expanded = searchFocused && suggestions.isNotEmpty(),
                    onDismissRequest = { searchFocused = false },
                    properties = PopupProperties(focusable = false),
                    modifier = Modifier.widthIn(min = 260.dp, max = 380.dp)
                ) {
                    suggestions.take(8).forEach { suggestion ->
                        DropdownMenuItem(
                            text = { Text(suggestion.token, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                            trailingIcon = {
                                Text(
                                    uiString(suggestion.hintKey),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.muted
                                )
                            },
                            onClick = {
                                val next = applyLogcatSuggestion(state.query, suggestion.token)
                                searchSelection = TextRange(next.length)
                                viewModel.setQuery(next)
                            }
                        )
                    }
                }
            }

            LevelSegmentedBar(
                selected = state.minLevel,
                onSelect = viewModel::setLevel
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                LogcatToolbarIconButton(
                    tooltip = uiString("logcat.autoScroll"),
                    icon = Icons.Outlined.VerticalAlignBottom,
                    selected = state.autoScroll,
                    onClick = viewModel::toggleAutoScroll
                )
                val findShortcut = if (hostOs.isMacOS) "Cmd+F" else "Ctrl+F"
                LogcatToolbarIconButton(
                    tooltip = "${uiString("logcat.find")} ($findShortcut)",
                    icon = Icons.Outlined.FindInPage,
                    selected = findOpen,
                    onClick = { findOpen = !findOpen }
                )
                LogcatToolbarIconButton(
                    tooltip = uiString(if (state.paused) "logcat.resume" else "logcat.pause"),
                    icon = if (state.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    selected = state.paused,
                    accentColor = tokens.statusWarn,
                    softColor = tokens.statusWarnSoft,
                    onClick = viewModel::togglePause
                )
                LogcatToolbarIconButton(
                    tooltip = uiString("logcat.clear"),
                    icon = Icons.Outlined.DeleteSweep,
                    onClick = viewModel::clearLogs
                )
                LogcatToolbarIconButton(
                    tooltip = uiString("logcat.export"),
                    icon = Icons.Outlined.Download,
                    enabled = filtered.isNotEmpty(),
                    onClick = { viewModel.exportFilteredLogs(filtered) }
                )
                LogcatToolbarIconButton(
                    tooltip = uiString("logcat.screenshot"),
                    icon = Icons.Outlined.PhotoCamera,
                    onClick = viewModel::takeScreenshot
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = tokens.rule)

        // Row 2: Slim 34.dp utility bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(tokens.panel)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DesktopTooltip(text = "${uiString("logcat.outputDir")}: ${state.outputDir}") {
                Surface(
                    onClick = viewModel::pickOutputDir,
                    shape = RoundedCornerShape(tokens.controlRadius),
                    color = Color.Transparent,
                    modifier = Modifier.height(24.dp).pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = tokens.muted, modifier = Modifier.size(14.dp))
                        Text(
                            text = state.outputDir,
                            fontSize = 11.sp,
                            color = tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 260.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Surface(
                onClick = viewModel::toggleRecordWithLog,
                shape = RoundedCornerShape(tokens.controlRadius),
                color = if (state.recordWithLog) tokens.accentSoft else tokens.card,
                border = BorderStroke(1.dp, if (state.recordWithLog) tokens.accent.copy(alpha = 0.55f) else tokens.rule),
                modifier = Modifier.height(24.dp).pointerHoverIcon(PointerIcon.Hand)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (state.recordWithLog) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(12.dp))
                    }
                    Text(
                        text = uiString("logcat.record.withLog"),
                        fontSize = 11.sp,
                        color = if (state.recordWithLog) tokens.ink else tokens.muted,
                        maxLines = 1
                    )
                }
            }

            Surface(
                onClick = viewModel::toggleLogCapture,
                shape = RoundedCornerShape(tokens.controlRadius),
                color = if (state.capturingLog) tokens.statusDanger else tokens.card,
                border = BorderStroke(1.dp, if (state.capturingLog) tokens.statusDanger else tokens.rule),
                modifier = Modifier.height(24.dp).pointerHoverIcon(PointerIcon.Hand)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (state.capturingLog) Icons.Outlined.Stop else Icons.Outlined.Description,
                        contentDescription = null,
                        tint = if (state.capturingLog) Color.White else tokens.muted,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = uiString(if (state.capturingLog) "logcat.capture.stop" else "logcat.capture.start"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (state.capturingLog) Color.White else tokens.ink,
                        maxLines = 1
                    )
                }
            }

            val recordLabel = if (state.recording) {
                val mins = state.recordingSeconds / 60
                val secs = state.recordingSeconds % 60
                "${uiString("logcat.record.stop")} · %02d:%02d".format(mins, secs)
            } else {
                uiString("logcat.record.start")
            }
            Surface(
                onClick = viewModel::toggleScreenRecord,
                shape = RoundedCornerShape(tokens.controlRadius),
                color = if (state.recording) tokens.statusDanger else tokens.accent,
                modifier = Modifier.height(24.dp).pointerHoverIcon(PointerIcon.Hand)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (state.recording) Icons.Outlined.Stop else Icons.Outlined.FiberManualRecord,
                        contentDescription = null,
                        tint = if (state.recording) Color.White else tokens.onAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = recordLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (state.recording) Color.White else tokens.onAccent,
                        maxLines = 1
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = tokens.rule)

        // Optional Find Bar
        if (findOpen) {
            LogcatFindBar(
                options = findOptions,
                onOptionsChange = { next ->
                    if (next.query != findQuery) findQuery = next.query
                    if (next.matchCase != state.findMatchCase) viewModel.toggleFindMatchCase()
                    if (next.wholeWord != state.findWholeWord) viewModel.toggleFindWholeWord()
                    if (next.regex != state.findRegex) viewModel.toggleFindRegex()
                },
                matchCount = matchedIndices.size,
                activeMatchPos = activeMatchPos,
                focusRequester = findFocusRequester,
                onPrev = { jumpToMatch(activeMatchPos - 1) },
                onNext = { jumpToMatch(activeMatchPos + 1) },
                onClose = { findOpen = false }
            )
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        }

        // Structured Column Header Row (26.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(tokens.panel)
                .padding(start = 12.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = uiString("logcat.col.time"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.muted,
                modifier = Modifier.width(COL_TIME_WIDTH),
                maxLines = 1
            )
            Text(
                text = uiString("logcat.col.pid"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.muted,
                modifier = Modifier.width(COL_PID_WIDTH),
                maxLines = 1
            )
            Text(
                text = uiString("logcat.col.level"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.muted,
                modifier = Modifier.width(COL_LEVEL_WIDTH),
                maxLines = 1
            )
            Text(
                text = uiString("logcat.col.tag"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.muted,
                modifier = Modifier.width(COL_TAG_WIDTH),
                maxLines = 1
            )
            Text(
                text = uiString("logcat.col.message"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.muted,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)

        // Log Viewport
        Box(Modifier.weight(1f).fillMaxWidth().background(tokens.canvas)) {
            if (filtered.isEmpty()) {
                WorkspaceEmpty(Icons.Outlined.Terminal, uiString("logcat.empty"), modifier = Modifier.fillMaxSize())
            } else {
                val activeEntryId = matchedIndices.getOrNull(activeMatchPos)?.let { filtered.getOrNull(it)?.id }
                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(filtered, key = { it.id }) { entry ->
                            LogcatStructuredRow(
                                entry = entry,
                                findRegex = findRegex,
                                isActiveMatch = entry.id == activeEntryId,
                                tokens = tokens
                            )
                        }
                    }
                }
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 3.dp)
                )
            }
        }

        // Bottom 24.dp micro-status bar
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(tokens.panel)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = uiString("logcat.status.summary", filtered.size, state.entries.size),
                    fontSize = 11.sp,
                    color = tokens.muted,
                    maxLines = 1
                )
                val statusLabel = when {
                    state.paused -> uiString("logcat.status.paused")
                    state.autoScroll -> uiString("logcat.status.autoScrollOn")
                    else -> null
                }
                if (statusLabel != null) {
                    Text(
                        text = "· $statusLabel",
                        fontSize = 11.sp,
                        color = if (state.paused) tokens.statusWarn else tokens.muted,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = "UTF-8 · Monospace",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = tokens.muted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LevelSegmentedBar(
    selected: LogLevel,
    onSelect: (LogLevel) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule),
        modifier = Modifier.height(30.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogLevel.entries.forEachIndexed { index, level ->
                if (index > 0) {
                    Box(Modifier.width(1.dp).fillMaxHeight().background(tokens.rule))
                }
                val isSelected = level == selected
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .fillMaxHeight()
                        .background(if (isSelected) tokens.accent else Color.Transparent)
                        .clickable { onSelect(level) }
                        .pointerHoverIcon(PointerIcon.Hand),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = level.code.toString(),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) tokens.onAccent else tokens.muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun LogcatToolbarIconButton(
    tooltip: String,
    icon: ImageVector,
    selected: Boolean = false,
    enabled: Boolean = true,
    accentColor: Color? = null,
    softColor: Color? = null,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val activeInk = accentColor ?: tokens.accent
    val activeBg = softColor ?: tokens.accentSoft
    DesktopTooltip(text = tooltip) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(tokens.controlRadius),
            color = if (selected) activeBg else Color.Transparent,
            border = if (selected) BorderStroke(1.dp, activeInk.copy(alpha = 0.55f)) else null,
            modifier = Modifier
                .size(30.dp)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = tooltip,
                    tint = when {
                        !enabled -> tokens.muted.copy(alpha = 0.4f)
                        selected -> activeInk
                        else -> tokens.muted
                    },
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun LogcatFindBar(
    options: LogcatFindOptions,
    onOptionsChange: (LogcatFindOptions) -> Unit,
    matchCount: Int,
    activeMatchPos: Int,
    focusRequester: FocusRequester,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(tokens.panel)
            .padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(tokens.controlRadius),
            color = tokens.card,
            border = BorderStroke(1.dp, if (focused) tokens.accent else tokens.rule),
            modifier = Modifier.weight(1f).height(30.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = if (focused) tokens.accent else tokens.muted,
                    modifier = Modifier.size(14.dp)
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    val queryState = rememberTextFieldState(initialText = options.query)
                    var lastEmittedQuery by remember { mutableStateOf(options.query) }
                    val latestOptions by rememberUpdatedState(options)
                    val latestOnOptionsChange by rememberUpdatedState(onOptionsChange)

                    LaunchedEffect(options.query) {
                        if (options.query != lastEmittedQuery && queryState.text.toString() != options.query) {
                            lastEmittedQuery = options.query
                            queryState.setTextAndPlaceCursorAtEnd(options.query)
                        }
                    }
                    LaunchedEffect(queryState) {
                        snapshotFlow { queryState.text.toString() }
                            .collect { text ->
                                if (text != latestOptions.query) {
                                    lastEmittedQuery = text
                                    latestOnOptionsChange(latestOptions.copy(query = text))
                                }
                            }
                    }

                    if (queryState.text.isEmpty()) {
                        Text(
                            text = uiString("logcat.find.hint"),
                            fontSize = 12.sp,
                            color = tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        state = queryState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = tokens.ink,
                            fontSize = 12.sp
                        ),
                        cursorBrush = SolidColor(tokens.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { onNext() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .registerFocusInput()
                            .onFocusChanged { focused = it.isFocused }
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) {
                                    if (e.isShiftPressed) onPrev() else onNext()
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FindOptionToggle(
                        label = "Cc",
                        selected = options.matchCase,
                        onClick = { onOptionsChange(options.copy(matchCase = !options.matchCase)) }
                    )
                    FindOptionToggle(
                        label = "W",
                        selected = options.wholeWord,
                        onClick = { onOptionsChange(options.copy(wholeWord = !options.wholeWord)) }
                    )
                    FindOptionToggle(
                        label = ".*",
                        selected = options.regex,
                        onClick = { onOptionsChange(options.copy(regex = !options.regex)) }
                    )
                }
            }
        }
        val countLabel = if (matchCount == 0) "0 / 0" else "${activeMatchPos + 1} / $matchCount"
        Text(
            text = countLabel,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = tokens.muted,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        LogcatToolbarIconButton(
            tooltip = uiString("logcat.find.prev"),
            icon = Icons.Outlined.KeyboardArrowUp,
            enabled = matchCount > 0,
            onClick = onPrev
        )
        LogcatToolbarIconButton(
            tooltip = uiString("logcat.find.next"),
            icon = Icons.Outlined.KeyboardArrowDown,
            enabled = matchCount > 0,
            onClick = onNext
        )
        LogcatToolbarIconButton(
            tooltip = uiString("action.close"),
            icon = Icons.Outlined.Close,
            onClick = onClose
        )
    }
}

@Composable
private fun LogcatStructuredRow(
    entry: LogcatEntry,
    findRegex: Regex?,
    isActiveMatch: Boolean,
    tokens: DesktopTokens
) {
    val rowBackground = when {
        isActiveMatch -> tokens.accentSoft.copy(alpha = 0.55f)
        entry.level == LogLevel.Error -> tokens.statusDangerSoft.copy(alpha = 0.65f)
        entry.level == LogLevel.Warn -> tokens.statusWarnSoft.copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    val (badgeBg, badgeFg) = when (entry.level) {
        LogLevel.Verbose, LogLevel.Debug -> tokens.controlFill to tokens.muted
        LogLevel.Info -> tokens.statusOnlineSoft to tokens.statusOnline
        LogLevel.Warn -> tokens.statusWarnSoft to tokens.statusWarn
        LogLevel.Error -> tokens.statusDangerSoft to tokens.statusDanger
    }
    val timestamp = remember(entry.id, entry.raw, entry.pid) {
        extractLogcatTimestamp(entry)
    }
    val highlightedTimestamp = remember(timestamp, findRegex, isActiveMatch, tokens) {
        highlightMatches(timestamp, findRegex, isActiveMatch, tokens)
    }
    val highlightedPid = remember(entry.pid, findRegex, isActiveMatch, tokens) {
        highlightMatches(entry.pid, findRegex, isActiveMatch, tokens)
    }
    val highlightedTag = remember(entry.tag, findRegex, isActiveMatch, tokens) {
        highlightMatches(entry.tag, findRegex, isActiveMatch, tokens)
    }
    val highlightedMessage = remember(entry.message, findRegex, isActiveMatch, tokens) {
        highlightMatches(entry.message, findRegex, isActiveMatch, tokens)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .padding(start = 12.dp, end = 20.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (highlightedTimestamp != null) {
            Text(
                text = highlightedTimestamp,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.muted,
                maxLines = 1,
                modifier = Modifier.width(COL_TIME_WIDTH)
            )
        } else {
            Text(
                text = timestamp,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.muted,
                maxLines = 1,
                modifier = Modifier.width(COL_TIME_WIDTH)
            )
        }
        if (highlightedPid != null) {
            Text(
                text = highlightedPid,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.muted,
                maxLines = 1,
                modifier = Modifier.width(COL_PID_WIDTH)
            )
        } else {
            Text(
                text = entry.pid,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.muted,
                maxLines = 1,
                modifier = Modifier.width(COL_PID_WIDTH)
            )
        }
        Box(
            modifier = Modifier.width(COL_LEVEL_WIDTH).height(17.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(width = 20.dp, height = 15.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = entry.level.code.toString(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeFg,
                    maxLines = 1
                )
            }
        }
        if (highlightedTag != null) {
            Text(
                text = highlightedTag,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.ink.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(COL_TAG_WIDTH)
            )
        } else {
            Text(
                text = entry.tag,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.ink.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(COL_TAG_WIDTH)
            )
        }
        if (highlightedMessage != null) {
            Text(
                text = highlightedMessage,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.ink,
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = entry.message,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.ink,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun highlightMatches(
    text: String,
    findRegex: Regex?,
    isActiveLine: Boolean,
    tokens: DesktopTokens
): AnnotatedString? {
    if (findRegex == null || text.isEmpty()) return null
    val matches = findRegex.findAll(text).filterNot { it.range.isEmpty() }.toList()
    if (matches.isEmpty()) return null
    val bg = if (isActiveLine) tokens.accent else tokens.statusWarnSoft
    val fg = if (isActiveLine) tokens.onAccent else tokens.ink
    return buildAnnotatedString {
        append(text)
        matches.forEach { match ->
            addStyle(
                SpanStyle(background = bg, color = fg, fontWeight = FontWeight.SemiBold),
                match.range.first,
                match.range.last + 1
            )
        }
    }
}

@Composable
private fun FindOptionToggle(label: String, selected: Boolean, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(tokens.controlRadius),
        color = if (selected) tokens.accentSoft else Color.Transparent,
        contentColor = if (selected) tokens.accent else tokens.muted,
        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}
