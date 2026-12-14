package me.newbieeming.screen.debug

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DesktopFilterChip
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.WorkspaceEmpty
import me.newbieeming.component.WorkspaceSearch
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import org.jetbrains.skiko.hostOs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogcatTab(viewModel: LogcatViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        viewModel.clearMessage()
    }

    DisposableEffect(Unit) {
        viewModel.setVisible(true)
        onDispose { viewModel.setVisible(false) }
    }

    if (state.device == null || state.device !== activeDevice) {
        EmptyScreen()
        return
    }

    val parsedFilter = remember(state.query) { LogcatFilter.parse(state.query) }
    val filtered = remember(state.entries, state.minLevel, parsedFilter, state.pidToPackage) {
        state.entries.filter { entry ->
            parsedFilter.matches(entry, state.minLevel, state.pidToPackage)
        }
    }
    val knownPackages = remember(state.pidToPackage) {
        state.pidToPackage.values.asSequence().filter { '.' in it }.distinct().sorted().toList()
    }
    val knownTags = remember(state.entries) {
        state.entries.asSequence().map { it.tag }.filter { it.isNotBlank() }.distinct().take(40).toList()
    }
    val suggestions = remember(state.query, knownPackages, knownTags) {
        logcatSuggestions(state.query, knownPackages, knownTags)
    }
    var searchFocused by remember { mutableStateOf(false) }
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
    val findRegex = remember(findOptions) { buildFindRegex(findOptions) }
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

    LaunchedEffect(filtered.size, state.autoScroll, state.paused) {
        if (state.autoScroll && !state.paused && filtered.isNotEmpty()) {
            listState.scrollToItem(filtered.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp)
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
            },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f).widthIn(min = 240.dp)) {
                WorkspaceSearch(
                    value = searchFieldValue,
                    onValueChange = { fieldValue ->
                        searchSelection = fieldValue.selection
                        viewModel.setQuery(fieldValue.text)
                    },
                    placeholder = uiString("logcat.search"),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { searchFocused = it.isFocused }
                )
                DropdownMenu(
                    expanded = searchFocused && suggestions.isNotEmpty(),
                    onDismissRequest = { searchFocused = false },
                    properties = PopupProperties(focusable = false),
                    modifier = Modifier.widthIn(min = 260.dp, max = 380.dp)
                ) {
                    suggestions.take(8).forEach { suggestion ->
                        DropdownMenuItem(
                            text = { Text(suggestion.token, fontFamily = FontFamily.Monospace, fontSize = 13.sp) },
                            trailingIcon = {
                                Text(
                                    uiString(suggestion.hintKey),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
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
            DesktopFilterChip(
                selected = state.autoScroll,
                onClick = viewModel::toggleAutoScroll,
                label = { Text(uiString("logcat.autoScroll"), maxLines = 1) },
                leadingIcon = if (state.autoScroll) ({
                    Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize))
                }) else null
            )
            val findShortcut = if (hostOs.isMacOS) "Cmd+F" else "Ctrl+F"
            TooltipIconButton(
                tooltip = "${uiString("logcat.find")} ($findShortcut)",
                onClick = { findOpen = !findOpen }
            ) {
                Icon(
                    Icons.Outlined.FindInPage,
                    uiString("logcat.find"),
                    tint = if (findOpen) colors.primary else LocalContentColor.current
                )
            }
            TooltipIconButton(
                tooltip = uiString(if (state.paused) "logcat.resume" else "logcat.pause"),
                onClick = viewModel::togglePause
            ) {
                Icon(
                    if (state.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    uiString(if (state.paused) "logcat.resume" else "logcat.pause")
                )
            }
            TooltipIconButton(tooltip = uiString("logcat.clear"), onClick = viewModel::clearLogs) {
                Icon(Icons.Outlined.DeleteSweep, uiString("logcat.clear"))
            }
            TooltipIconButton(
                tooltip = uiString("logcat.export"),
                onClick = { viewModel.exportFilteredLogs(filtered) },
                enabled = filtered.isNotEmpty()
            ) {
                Icon(Icons.Outlined.Download, uiString("logcat.export"))
            }
            TooltipIconButton(tooltip = uiString("logcat.screenshot"), onClick = viewModel::takeScreenshot) {
                Icon(Icons.Outlined.PhotoCamera, uiString("logcat.screenshot"))
            }
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = viewModel::pickOutputDir) {
                    Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${uiString("logcat.outputDir")}: ${state.outputDir}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 280.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                DesktopFilterChip(
                    selected = state.recordWithLog,
                    onClick = viewModel::toggleRecordWithLog,
                    label = { Text(uiString("logcat.record.withLog"), maxLines = 1) },
                    leadingIcon = if (state.recordWithLog) ({
                        Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize))
                    }) else null
                )
                if (state.capturingLog) {
                    Button(
                        onClick = viewModel::toggleLogCapture,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError
                        )
                    ) {
                        Icon(Icons.Outlined.Stop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uiString("logcat.capture.stop"), maxLines = 1)
                    }
                } else {
                    FilledTonalButton(onClick = viewModel::toggleLogCapture) {
                        Icon(Icons.Outlined.Description, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uiString("logcat.capture.start"), maxLines = 1)
                    }
                }
                if (state.recording) {
                    val mins = state.recordingSeconds / 60
                    val secs = state.recordingSeconds % 60
                    val timeLabel = "%02d:%02d".format(mins, secs)
                    Button(
                        onClick = viewModel::toggleScreenRecord,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError
                        )
                    ) {
                        Icon(Icons.Outlined.Stop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${uiString("logcat.record.stop")} · $timeLabel", maxLines = 1)
                    }
                } else {
                    Button(onClick = viewModel::toggleScreenRecord) {
                        Icon(Icons.Outlined.FiberManualRecord, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uiString("logcat.record.start"), maxLines = 1)
                    }
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainerLow,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            Column(Modifier.fillMaxSize()) {
                if (findOpen) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { findQuery = it },
                            placeholder = { Text(uiString("logcat.find.hint"), maxLines = 1) },
                            leadingIcon = { Icon(Icons.Outlined.Search, null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(end = 6.dp)
                                ) {
                                    FindOptionToggle(
                                        label = "Cc",
                                        selected = state.findMatchCase,
                                        onClick = viewModel::toggleFindMatchCase
                                    )
                                    FindOptionToggle(
                                        label = "W",
                                        selected = state.findWholeWord,
                                        onClick = viewModel::toggleFindWholeWord
                                    )
                                    FindOptionToggle(
                                        label = ".*",
                                        selected = state.findRegex,
                                        onClick = viewModel::toggleFindRegex
                                    )
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { jumpToMatch(activeMatchPos + 1) }),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(findFocusRequester)
                                .onPreviewKeyEvent { e ->
                                    if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) {
                                        jumpToMatch(if (e.isShiftPressed) activeMatchPos - 1 else activeMatchPos + 1)
                                        true
                                    } else {
                                        false
                                    }
                                }
                        )
                        val countLabel = if (matchedIndices.isEmpty()) "0 / 0" else "${activeMatchPos + 1} / ${matchedIndices.size}"
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        IconButton(
                            onClick = { jumpToMatch(activeMatchPos - 1) },
                            enabled = matchedIndices.isNotEmpty(),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowUp, uiString("logcat.find.prev"), modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { jumpToMatch(activeMatchPos + 1) },
                            enabled = matchedIndices.isNotEmpty(),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowDown, uiString("logcat.find.next"), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { findOpen = false }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.Close, uiString("action.close"), modifier = Modifier.size(18.dp))
                        }
                    }
                    HorizontalDivider()
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (filtered.isEmpty()) {
                        WorkspaceEmpty(Icons.Outlined.Terminal, uiString("logcat.empty"), modifier = Modifier.fillMaxSize())
                    } else {
                        SelectionContainer {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                val activeEntryId = matchedIndices.getOrNull(activeMatchPos)?.let { filtered.getOrNull(it)?.id }
                                items(filtered, key = { it.id }) { entry ->
                                    val textColor = when (entry.level) {
                                        LogLevel.Error -> colors.error
                                        LogLevel.Warn -> colors.tertiary
                                        LogLevel.Info -> colors.primary
                                        LogLevel.Debug -> colors.onSurface
                                        LogLevel.Verbose -> colors.onSurfaceVariant
                                    }
                                    val isActiveLine = entry.id == activeEntryId
                                    val styled = remember(entry.raw, findRegex, isActiveLine) {
                                        if (findRegex == null) null
                                        else buildAnnotatedString {
                                            append(entry.raw)
                                            val bg = if (isActiveLine) colors.primary else colors.tertiaryContainer
                                            val fg = if (isActiveLine) colors.onPrimary else colors.onTertiaryContainer
                                            findRegex.findAll(entry.raw).forEach { match ->
                                                if (!match.range.isEmpty()) {
                                                    addStyle(
                                                        SpanStyle(background = bg, color = fg, fontWeight = FontWeight.SemiBold),
                                                        match.range.first,
                                                        match.range.last + 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (styled != null) {
                                        Text(
                                            text = styled,
                                            color = textColor,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp
                                        )
                                    } else {
                                        Text(
                                            text = entry.raw,
                                            color = textColor,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }
                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(listState),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp, horizontal = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FindOptionToggle(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh.copy(alpha = 0f),
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}
