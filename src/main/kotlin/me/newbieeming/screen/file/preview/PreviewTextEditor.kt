package me.newbieeming.screen.file.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Scroll2DScope
import androidx.compose.foundation.gestures.Scrollable2DState
import androidx.compose.foundation.gestures.scrollable2D
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.uiString
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import org.jetbrains.skiko.hostOs
import kotlin.math.roundToInt

private const val WRAP_WIDTH_SAFETY_PX = 2f
private const val FIND_MATCH_BG_ALPHA = 0.28f
private const val FIND_ACTIVE_BG_ALPHA = 0.50f
private const val GUTTER_MIN_WIDTH_DP = 52
private const val GUTTER_RIGHT_PADDING_DP = 12
private const val GUTTER_SAFETY_DP = 8
private const val NO_WRAP_BOTTOM_PADDING_DP =
    PREVIEW_CONTENT_PADDING_DP + PREVIEW_SCROLLBAR_THICKNESS_DP + PREVIEW_TIGHT_GAP_DP
private const val HORIZONTAL_SCROLLBAR_END_INSET_DP =
    PREVIEW_CONTENT_PADDING_DP + PREVIEW_SCROLLBAR_THICKNESS_DP
private const val SCROLL_AXIS_INVERT = -1f
private const val SCROLL_AXIS_NORMAL = 1f

/**
 * 渲染文本预览主体，依据布局安全预算自动切换常规可编辑视口或超大文件只读分段视口
 */
@Composable
internal fun PreviewTextBody(
    content: FilePreviewContent.Text,
    fileName: String,
    wrapText: Boolean,
    minimapExpanded: Boolean,
    fontSizeSp: Int,
    editable: Boolean,
    editState: PreviewTextEditState,
    findController: PreviewFindController,
    onToggleMinimap: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val syntaxColors = remember(tokens) {
        PreviewSyntaxColors(
            key = tokens.accent,
            string = tokens.statusOnline,
            number = tokens.statusWarn,
            comment = tokens.muted,
            punctuation = tokens.muted
        )
    }
    val codeStyle = remember(tokens, fontSizeSp) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = fontSizeSp.sp,
            lineHeight = previewLineHeightSp(fontSizeSp).sp,
            lineHeightStyle = PREVIEW_LINE_HEIGHT_STYLE,
            color = tokens.ink
        )
    }
    val fieldValue = editState.editorValue
    val editorText = fieldValue.text
    val lineIndex = remember(editorText) { buildPreviewLineIndex(editorText) }
    val totalLineCount = lineIndex.lineCount.coerceAtLeast(1)
    val gutterWidthDp = remember(totalLineCount, codeStyle, textMeasurer, density) {
        val sample = totalLineCount.toString()
        val widthPx = textMeasurer.measure(text = sample, style = codeStyle, softWrap = false, maxLines = 1).size.width
        with(density) {
            (widthPx.toDp() + GUTTER_RIGHT_PADDING_DP.dp + GUTTER_SAFETY_DP.dp).coerceAtLeast(GUTTER_MIN_WIDTH_DP.dp)
        }
    }
    val largeLayoutFallback = remember(totalLineCount, editorText.length, fontSizeSp, density.density) {
        exceedsEditableLayoutBudget(totalLineCount, editorText.length, fontSizeSp, density.density)
    }
    val badgeKey = resolvePreviewBadgeKey(content.truncated, largeLayoutFallback, content.readOnlyReasonKey)
    if (largeLayoutFallback) {
        PreviewWindowedReadOnlyBody(
            text = editorText,
            lineIndex = lineIndex,
            gutterWidthDp = gutterWidthDp,
            codeStyle = codeStyle,
            wrapText = wrapText,
            badgeKey = badgeKey,
            findController = findController
        )
        return
    }
    val effectiveEditable = editable && content.readOnlyReasonKey == null
    PreviewRegularTextBody(
        editorText = editorText,
        fileName = fileName,
        badgeKey = badgeKey,
        gutterWidthDp = gutterWidthDp,
        totalLineCount = totalLineCount,
        lineIndex = lineIndex,
        syntaxColors = syntaxColors,
        codeStyle = codeStyle,
        wrapText = wrapText,
        minimapExpanded = minimapExpanded,
        editable = effectiveEditable,
        editState = editState,
        findController = findController,
        onToggleMinimap = onToggleMinimap
    )
}

private fun resolvePreviewBadgeKey(
    truncated: Boolean,
    largeLayoutFallback: Boolean,
    readOnlyReasonKey: String?
): String? = when {
    truncated -> "file.preview.truncated"
    largeLayoutFallback -> "file.preview.largeLayoutReadonly"
    else -> readOnlyReasonKey
}

@Composable
private fun PreviewRegularTextBody(
    editorText: String,
    fileName: String,
    badgeKey: String?,
    gutterWidthDp: Dp,
    totalLineCount: Int,
    lineIndex: PreviewLineIndex,
    syntaxColors: PreviewSyntaxColors,
    codeStyle: TextStyle,
    wrapText: Boolean,
    minimapExpanded: Boolean,
    editable: Boolean,
    editState: PreviewTextEditState,
    findController: PreviewFindController,
    onToggleMinimap: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val selection = editState.editorValue.selection
    val wrapSpaceWidthPx = remember(codeStyle, textMeasurer) {
        textMeasurer.measure(text = " ", style = codeStyle, softWrap = false, maxLines = 1).size.width.toFloat()
    }
    val minimapLines = remember(editorText, fileName, minimapExpanded, lineIndex) {
        if (minimapExpanded) buildPreviewMinimapLines(editorText, fileName, lineIndex) else emptyList()
    }
    val selectedLineRange = remember(editorText, selection, minimapExpanded, lineIndex) {
        if (!minimapExpanded || selection.start < 0) null
        else resolveSelectedLineRange(editorText, selection, lineIndex)
    }
    val findResult = findController.result
    val findMatchLines = remember(findResult.matches, minimapExpanded, lineIndex) {
        if (!minimapExpanded || findResult.matches.isEmpty()) emptyList()
        else findResult.matches.map { lineIndex.lineIndexAt(it.first) }
    }
    val verticalState = rememberScrollState()
    val horizontalState = rememberScrollState()
    val scrollbarStyle = remember(tokens) { previewScrollbarStyle(tokens) }
    BoxWithConstraints(Modifier.fillMaxSize().background(tokens.canvas)) {
        val availableTextWidthPx = calculateAvailableTextWidthPx(maxWidth, minimapExpanded, gutterWidthDp, density)
        val syntaxAndWrap = rememberSyntaxAndWrap(
            editorText = editorText,
            fileName = fileName,
            syntaxColors = syntaxColors,
            wrapText = wrapText,
            wrapSpaceWidthPx = wrapSpaceWidthPx,
            codeStyle = codeStyle,
            availableTextWidthPx = availableTextWidthPx,
            textMeasurer = textMeasurer
        )
        val highlighted = rememberHighlightedWithFind(syntaxAndWrap, findResult, findController.activeIndex)
        Row(Modifier.fillMaxSize()) {
            PreviewCodeViewport(
                badgeKey = badgeKey,
                gutterWidthDp = gutterWidthDp,
                wrapText = wrapText,
                editState = editState,
                highlighted = highlighted,
                codeStyle = codeStyle,
                verticalState = verticalState,
                horizontalState = horizontalState,
                scrollbarStyle = scrollbarStyle,
                editable = editable,
                minimapExpanded = minimapExpanded,
                findOpen = findController.isOpen,
                findResult = findResult,
                activeFindIndex = findController.activeIndex,
                hasFindJumped = findController.hasJumped,
                findJumpRequest = findController.jumpRequest,
                findJumpDelta = findController.jumpDelta,
                onCommitFindJump = findController::commitJump,
                onToggleMinimap = onToggleMinimap,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            if (minimapExpanded) {
                VerticalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
                PreviewMinimap(
                    lines = minimapLines,
                    totalLineCount = totalLineCount,
                    syntaxColors = syntaxColors,
                    verticalState = verticalState,
                    selectedLineRange = selectedLineRange,
                    collapsedSelection = selection.start == selection.end,
                    findMatchLines = findMatchLines,
                    activeFindIndex = findController.activeIndex,
                    modifier = Modifier.width(MINIMAP_WIDTH_DP.dp).fillMaxHeight()
                )
            }
        }
    }
}

private fun calculateAvailableTextWidthPx(
    maxWidth: Dp,
    minimapExpanded: Boolean,
    gutterWidthDp: Dp,
    density: androidx.compose.ui.unit.Density
): Float {
    val minimapReservedWidth = if (minimapExpanded) MINIMAP_WIDTH_DP.dp + PREVIEW_HAIRLINE_DP.dp else 0.dp
    return with(density) {
        (
            maxWidth -
                minimapReservedWidth -
                PREVIEW_CONTENT_PADDING_DP.dp -
                gutterWidthDp -
                PREVIEW_SCROLLBAR_THICKNESS_DP.dp -
                PREVIEW_CONTENT_PADDING_DP.dp
        ).toPx() - WRAP_WIDTH_SAFETY_PX
    }.coerceAtLeast(0f)
}

@Composable
private fun rememberSyntaxAndWrap(
    editorText: String,
    fileName: String,
    syntaxColors: PreviewSyntaxColors,
    wrapText: Boolean,
    wrapSpaceWidthPx: Float,
    codeStyle: TextStyle,
    availableTextWidthPx: Float,
    textMeasurer: androidx.compose.ui.text.TextMeasurer
): HighlightedPreviewText = remember(
    editorText,
    fileName,
    syntaxColors,
    wrapText,
    wrapSpaceWidthPx,
    codeStyle,
    availableTextWidthPx,
    textMeasurer
) {
    highlightPreviewSyntaxAndWrap(
        text = editorText,
        fileName = fileName,
        colors = syntaxColors,
        wrapSpaceWidthPx = wrapSpaceWidthPx.takeIf { wrapText },
        maxLineWidthPx = availableTextWidthPx.takeIf { wrapText },
        measureLineWidthPx = { line ->
            textMeasurer.measure(text = line, style = codeStyle, softWrap = false, maxLines = 1).size.width.toFloat()
        }
    )
}

@Composable
private fun rememberHighlightedWithFind(
    syntaxAndWrap: HighlightedPreviewText,
    findResult: PreviewFindResult,
    activeFindIndex: Int
): HighlightedPreviewText {
    val tokens = LocalDesktopTokens.current
    return remember(syntaxAndWrap, findResult.matches, activeFindIndex, tokens.statusWarn, tokens.accent) {
        if (findResult.matches.isEmpty()) {
            syntaxAndWrap
        } else {
            val overlaid = applyFindHighlightsToTransformed(
                base = syntaxAndWrap,
                matches = findResult.matches,
                activeIndex = activeFindIndex,
                matchBackground = tokens.statusWarn.copy(alpha = FIND_MATCH_BG_ALPHA),
                activeBackground = tokens.accent.copy(alpha = FIND_ACTIVE_BG_ALPHA)
            )
            syntaxAndWrap.copy(text = overlaid)
        }
    }
}

@Composable
private fun PreviewWindowedReadOnlyBody(
    text: String,
    lineIndex: PreviewLineIndex,
    gutterWidthDp: Dp,
    codeStyle: TextStyle,
    wrapText: Boolean,
    badgeKey: String?,
    findController: PreviewFindController
) {
    val tokens = LocalDesktopTokens.current
    val listState = rememberLazyListState()
    val horizontalState = rememberScrollState()
    val scrollbarStyle = remember(tokens) { previewScrollbarStyle(tokens) }
    val lineCount = lineIndex.lineCount.coerceAtLeast(1)
    LaunchedEffect(findController.jumpRequest) {
        val matches = findController.result.matches
        if (findController.jumpRequest <= 0 || !findController.isOpen || matches.isEmpty()) return@LaunchedEffect
        val targetIndex = stepPreviewMatchIndex(findController.activeIndex, matches.size, findController.jumpDelta)
        findController.commitJump(targetIndex)
        val lineNo = lineIndex.lineIndexAt(matches[targetIndex].first).coerceIn(0, lineCount - 1)
        listState.scrollToItem(lineNo)
    }
    Box(Modifier.fillMaxSize().background(tokens.canvas)) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = PREVIEW_CONTENT_PADDING_DP.dp,
                        top = PREVIEW_CONTENT_PADDING_DP.dp,
                        bottom = PREVIEW_CONTENT_PADDING_DP.dp,
                        end = PREVIEW_SCROLLBAR_THICKNESS_DP.dp
                    )
                    .then(if (wrapText) Modifier else Modifier.horizontalScroll(horizontalState))
            ) {
                items(count = lineCount) { index ->
                    PreviewWindowedLineRow(index, text, lineIndex, gutterWidthDp, codeStyle, wrapText)
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = PREVIEW_STANDARD_GAP_DP.dp),
            style = scrollbarStyle
        )
        if (badgeKey != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = PREVIEW_CONTENT_PADDING_DP.dp, end = HORIZONTAL_SCROLLBAR_END_INSET_DP.dp)
            ) {
                PreviewBadge(uiString(badgeKey))
            }
        }
    }
}

@Composable
private fun PreviewWindowedLineRow(
    index: Int,
    text: String,
    lineIndex: PreviewLineIndex,
    gutterWidthDp: Dp,
    codeStyle: TextStyle,
    wrapText: Boolean
) {
    val tokens = LocalDesktopTokens.current
    val bounds = lineIndex.lineBounds(index, text.length)
    val lineText = text.substring(bounds.first, bounds.last.coerceAtLeast(bounds.first))
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = (index + 1).toString(),
            modifier = Modifier.width(gutterWidthDp).padding(end = GUTTER_RIGHT_PADDING_DP.dp),
            style = codeStyle.copy(color = tokens.muted),
            textAlign = TextAlign.End,
            softWrap = false,
            maxLines = 1
        )
        Text(
            text = lineText,
            style = codeStyle,
            softWrap = wrapText,
            maxLines = if (wrapText) Int.MAX_VALUE else 1
        )
    }
}

@Composable
private fun PreviewCodeViewport(
    badgeKey: String?,
    gutterWidthDp: Dp,
    wrapText: Boolean,
    editState: PreviewTextEditState,
    highlighted: HighlightedPreviewText,
    codeStyle: TextStyle,
    verticalState: ScrollState,
    horizontalState: ScrollState,
    scrollbarStyle: ScrollbarStyle,
    editable: Boolean,
    minimapExpanded: Boolean,
    findOpen: Boolean,
    findResult: PreviewFindResult,
    activeFindIndex: Int,
    hasFindJumped: Boolean,
    findJumpRequest: Int,
    findJumpDelta: Int,
    onCommitFindJump: (Int) -> Unit,
    onToggleMinimap: () -> Unit,
    modifier: Modifier
) {
    val fieldValue = editState.editorValue
    val editorText = fieldValue.text
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val highlightTransformation = remember(highlighted, editorText) {
        previewHighlightTransformation(highlighted, editorText)
    }
    val effectiveOffsetMapping = if (editorText.length == highlighted.sourceLength) {
        highlighted.offsetMapping
    } else {
        OffsetMapping.Identity
    }
    val lineNumbers = remember(editorText, textLayout, effectiveOffsetMapping) {
        buildLineNumberText(editorText, textLayout, effectiveOffsetMapping)
    }
    val contentTopPaddingPx = with(LocalDensity.current) { PREVIEW_CONTENT_PADDING_DP.dp.roundToPx() }
    val verticalAdapter = rememberScrollbarAdapter(verticalState)
    val horizontalAdapter = rememberScrollbarAdapter(horizontalState)
    PreviewFindScrollEffect(
        findOpen = findOpen,
        findResult = findResult,
        activeFindIndex = activeFindIndex,
        hasFindJumped = hasFindJumped,
        findJumpRequest = findJumpRequest,
        findJumpDelta = findJumpDelta,
        onCommitFindJump = onCommitFindJump,
        editorText = editorText,
        textLayout = textLayout,
        highlighted = highlighted,
        contentTopPaddingPx = contentTopPaddingPx,
        verticalState = verticalState,
        horizontalState = horizontalState,
        wrapText = wrapText
    )
    val layoutDirection = LocalLayoutDirection.current
    val horizontalSign = if (layoutDirection == LayoutDirection.Rtl) SCROLL_AXIS_NORMAL else SCROLL_AXIS_INVERT
    val scroll2DState = remember(verticalState, horizontalState, horizontalSign) {
        PreviewTwoAxisScrollState(verticalState, horizontalState, horizontalSign)
    }
    // Own both scroll axes on the viewport so short files, gutters, and padding also scroll horizontally
    val viewportModifier = if (wrapText) modifier else modifier.scrollable2D(state = scroll2DState)
    Box(viewportModifier) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(verticalState, enabled = wrapText)
                .padding(
                    start = PREVIEW_CONTENT_PADDING_DP.dp,
                    top = PREVIEW_CONTENT_PADDING_DP.dp,
                    bottom = if (wrapText) PREVIEW_CONTENT_PADDING_DP.dp else NO_WRAP_BOTTOM_PADDING_DP.dp,
                    end = PREVIEW_SCROLLBAR_THICKNESS_DP.dp
                )
        ) {
            Text(
                text = lineNumbers,
                modifier = Modifier.width(gutterWidthDp).padding(end = GUTTER_RIGHT_PADDING_DP.dp),
                style = codeStyle.copy(color = LocalDesktopTokens.current.muted),
                textAlign = TextAlign.End,
                softWrap = false
            )
            PreviewTextEditor(
                fieldValue = fieldValue,
                wrapText = wrapText,
                horizontalState = horizontalState,
                codeStyle = codeStyle,
                highlightTransformation = highlightTransformation,
                editable = editable,
                onValueChange = { editState.updateEditorValue(it, editable) },
                onUndo = { editState.undo(editable) },
                onRedo = { editState.redo(editable) },
                onTextLayout = { textLayout = it },
                modifier = Modifier.weight(1f)
            )
        }
        VerticalScrollbar(
            adapter = verticalAdapter,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = PREVIEW_STANDARD_GAP_DP.dp),
            style = scrollbarStyle
        )
        PreviewViewportOverlays(
            badgeKey = badgeKey,
            gutterWidthDp = gutterWidthDp,
            wrapText = wrapText,
            horizontalAdapter = horizontalAdapter,
            scrollbarStyle = scrollbarStyle,
            minimapExpanded = minimapExpanded,
            onToggleMinimap = onToggleMinimap
        )
    }
}

private fun previewHighlightTransformation(
    highlighted: HighlightedPreviewText,
    editorText: String
): VisualTransformation = VisualTransformation { input ->
    if (input.text.length == highlighted.sourceLength && input.text == editorText) {
        TransformedText(highlighted.text, highlighted.offsetMapping)
    } else {
        TransformedText(input, OffsetMapping.Identity)
    }
}

@Composable
private fun PreviewFindScrollEffect(
    findOpen: Boolean,
    findResult: PreviewFindResult,
    activeFindIndex: Int,
    hasFindJumped: Boolean,
    findJumpRequest: Int,
    findJumpDelta: Int,
    onCommitFindJump: (Int) -> Unit,
    editorText: String,
    textLayout: TextLayoutResult?,
    highlighted: HighlightedPreviewText,
    contentTopPaddingPx: Int,
    verticalState: ScrollState,
    horizontalState: ScrollState,
    wrapText: Boolean
) {
    val latestFindOpen by rememberUpdatedState(findOpen)
    val latestResult by rememberUpdatedState(findResult)
    val latestActiveIndex by rememberUpdatedState(activeFindIndex)
    val latestHasJumped by rememberUpdatedState(hasFindJumped)
    val latestDelta by rememberUpdatedState(findJumpDelta)
    val latestOnCommit by rememberUpdatedState(onCommitFindJump)
    val latestEditorText by rememberUpdatedState(editorText)
    val latestLayout by rememberUpdatedState(textLayout)
    val latestHighlighted by rememberUpdatedState(highlighted)
    val latestWrapText by rememberUpdatedState(wrapText)

    LaunchedEffect(findJumpRequest) {
        if (findJumpRequest <= 0 || !latestFindOpen) return@LaunchedEffect
        val matches = latestResult.matches
        val layout = latestLayout ?: return@LaunchedEffect
        val currentText = latestEditorText
        val currentHighlighted = latestHighlighted
        if (matches.isEmpty() || currentText.length != currentHighlighted.sourceLength) return@LaunchedEffect
        if (layout.layoutInput.text.length != currentHighlighted.text.length) return@LaunchedEffect
        val bounds = resolvePreviewMatchBounds(matches, currentText, currentHighlighted, layout, contentTopPaddingPx)
        val viewportTop = verticalState.value.toFloat()
        val viewportBottom = viewportTop + verticalState.viewportSize
        val targetIndex = resolvePreviewMatchJumpIndex(
            matchBounds = bounds,
            activeIndex = latestActiveIndex,
            viewportTop = viewportTop,
            viewportBottom = viewportBottom,
            delta = latestDelta,
            hasJumped = latestHasJumped
        )
        if (targetIndex < 0) return@LaunchedEffect
        latestOnCommit(targetIndex)
        scrollToPreviewMatch(
            match = matches[targetIndex],
            editorText = currentText,
            highlighted = currentHighlighted,
            layout = layout,
            contentTopPaddingPx = contentTopPaddingPx,
            verticalState = verticalState,
            horizontalState = horizontalState,
            wrapText = latestWrapText
        )
    }
}

private fun resolvePreviewMatchBounds(
    matches: List<IntRange>,
    editorText: String,
    highlighted: HighlightedPreviewText,
    layout: TextLayoutResult,
    contentTopPaddingPx: Int
): List<PreviewMatchBounds> {
    val layoutLength = layout.layoutInput.text.length
    return matches.map { match ->
        val startOriginal = match.first.coerceIn(0, editorText.length)
        val endOriginal = match.last.coerceIn(startOriginal, editorText.length)
        val mappedStart = highlighted.offsetMapping.originalToTransformed(startOriginal).coerceIn(0, layoutLength)
        val mappedEnd = highlighted.offsetMapping.originalToTransformed(endOriginal).coerceIn(mappedStart, layoutLength)
        val startLine = layout.getLineForOffset(mappedStart)
        val endLine = layout.getLineForOffset(mappedEnd)
        PreviewMatchBounds(
            top = layout.getLineTop(startLine) + contentTopPaddingPx,
            bottom = layout.getLineBottom(endLine) + contentTopPaddingPx
        )
    }
}

@Composable
private fun BoxScope.PreviewViewportOverlays(
    badgeKey: String?,
    gutterWidthDp: Dp,
    wrapText: Boolean,
    horizontalAdapter: ScrollbarAdapter,
    scrollbarStyle: ScrollbarStyle,
    minimapExpanded: Boolean,
    onToggleMinimap: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    if (!wrapText) {
        HorizontalScrollbar(
            adapter = horizontalAdapter,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = PREVIEW_CONTENT_PADDING_DP.dp + gutterWidthDp,
                    end = HORIZONTAL_SCROLLBAR_END_INSET_DP.dp,
                    bottom = PREVIEW_TIGHT_GAP_DP.dp
                ),
            style = scrollbarStyle
        )
    }
    Row(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(
                top = PREVIEW_CONTENT_PADDING_DP.dp,
                end = HORIZONTAL_SCROLLBAR_END_INSET_DP.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(PREVIEW_COMPACT_GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (badgeKey != null) PreviewBadge(uiString(badgeKey))
        Surface(
            shape = RoundedCornerShape(tokens.controlRadius),
            color = tokens.panel.copy(alpha = PREVIEW_FLOATING_ALPHA),
            border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
        ) {
            PreviewIconButton(
                icon = if (minimapExpanded) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                tooltip = uiString(
                    if (minimapExpanded) "file.preview.minimap.hide" else "file.preview.minimap.show"
                ),
                onClick = onToggleMinimap
            )
        }
    }
}

@Composable
private fun PreviewTextEditor(
    fieldValue: TextFieldValue,
    wrapText: Boolean,
    horizontalState: ScrollState,
    codeStyle: TextStyle,
    highlightTransformation: VisualTransformation,
    editable: Boolean,
    onValueChange: (TextFieldValue) -> Unit,
    onUndo: () -> Boolean,
    onRedo: () -> Boolean,
    onTextLayout: (TextLayoutResult) -> Unit,
    modifier: Modifier
) {
    val tokens = LocalDesktopTokens.current
    val containerModifier = if (wrapText) {
        modifier
    } else {
        // Keep layout and offset on the text column while pointer input is handled by the full viewport
        modifier.horizontalScroll(horizontalState, enabled = false)
    }
    val fieldModifier = (if (wrapText) Modifier.fillMaxWidth() else Modifier)
        .onPreviewKeyEvent { event -> handleEditorUndoRedoKey(event, editable, onUndo, onRedo) }
        .then(
            if (editable) Modifier
            else Modifier.semantics { contentDescription = uiString("file.preview.readonly") }
        )
        .padding(end = PREVIEW_CONTENT_PADDING_DP.dp)
    Box(modifier = containerModifier) {
        BasicTextField(
            value = fieldValue,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            readOnly = !editable,
            textStyle = codeStyle,
            cursorBrush = SolidColor(if (editable) tokens.accent else Color.Transparent),
            visualTransformation = highlightTransformation,
            onTextLayout = onTextLayout
        )
    }
}

private fun handleEditorUndoRedoKey(
    event: androidx.compose.ui.input.key.KeyEvent,
    editable: Boolean,
    onUndo: () -> Boolean,
    onRedo: () -> Boolean
): Boolean {
    if (event.type != KeyEventType.KeyDown || !editable || event.isAltPressed) return false
    val hasPrimary = if (hostOs.isMacOS) event.isMetaPressed && !event.isCtrlPressed
    else event.isCtrlPressed && !event.isMetaPressed
    if (!hasPrimary) return false
    if (event.key == Key.Z) {
        if (event.isShiftPressed) onRedo() else onUndo()
        return true
    }
    if (!hostOs.isMacOS && !event.isShiftPressed && event.key == Key.Y) {
        onRedo()
        return true
    }
    return false
}

private suspend fun scrollToPreviewMatch(
    match: IntRange,
    editorText: String,
    highlighted: HighlightedPreviewText,
    layout: TextLayoutResult,
    contentTopPaddingPx: Int,
    verticalState: ScrollState,
    horizontalState: ScrollState,
    wrapText: Boolean
) {
    val layoutLength = layout.layoutInput.text.length
    if (editorText.length != highlighted.sourceLength || layoutLength == 0) return
    val startOriginal = match.first.coerceIn(0, editorText.length)
    val endOriginal = (match.last + 1).coerceIn(startOriginal, editorText.length)
    val start = highlighted.offsetMapping.originalToTransformed(startOriginal).coerceIn(0, layoutLength - 1)
    val end = highlighted.offsetMapping.originalToTransformed(endOriginal).coerceIn(start, layoutLength)
    val startLine = layout.getLineForOffset(start)
    val endLine = layout.getLineForOffset((end - 1).coerceAtLeast(start).coerceAtMost(layoutLength - 1))
    val lineTop = layout.getLineTop(startLine).roundToInt() + contentTopPaddingPx
    val lineBottom = layout.getLineBottom(endLine).roundToInt() + contentTopPaddingPx
    val viewportBottom = verticalState.value + verticalState.viewportSize
    if (lineTop < verticalState.value || lineBottom > viewportBottom) {
        val centered = (lineTop + lineBottom - verticalState.viewportSize) / 2
        verticalState.scrollTo(centered.coerceIn(0, verticalState.maxValue))
    }
    if (wrapText) return
    val startBox = layout.getBoundingBox(start)
    val lineEnd = layout.getLineEnd(startLine)
    val lastMatchOffset = (end - 1)
        .coerceAtLeast(start)
        .coerceAtMost((lineEnd - 1).coerceAtLeast(start))
        .coerceAtMost(layoutLength - 1)
    val endBox = layout.getBoundingBox(lastMatchOffset)
    val viewportStart = horizontalState.value
    val viewportEnd = viewportStart + horizontalState.viewportSize
    when {
        startBox.left < viewportStart -> {
            horizontalState.scrollTo(startBox.left.roundToInt().coerceIn(0, horizontalState.maxValue))
        }
        endBox.right > viewportEnd -> {
            horizontalState.scrollTo(
                (endBox.right.roundToInt() - horizontalState.viewportSize)
                    .coerceIn(0, horizontalState.maxValue)
            )
        }
    }
}

private fun buildLineNumberText(
    text: String,
    layout: TextLayoutResult?,
    offsetMapping: OffsetMapping
): String {
    if (text.isEmpty()) return ""
    val builder = StringBuilder()
    var lineStart = 0
    var lineNumber = 1
    val maxOffset = layout?.layoutInput?.text?.length ?: 0
    while (lineStart <= text.length) {
        builder.append(lineNumber)
        val newline = text.indexOf('\n', lineStart)
        val lineEnd = if (newline < 0) text.length else newline
        if (lineEnd >= text.length) break
        val visualLineCount = if (layout == null || maxOffset == 0) {
            1
        } else {
            val mappedStart = offsetMapping.originalToTransformed(lineStart).coerceIn(0, maxOffset)
            val mappedEnd = offsetMapping.originalToTransformed((lineEnd - 1).coerceAtLeast(lineStart))
                .coerceIn(0, maxOffset)
            (layout.getLineForOffset(mappedEnd) - layout.getLineForOffset(mappedStart) + 1).coerceAtLeast(1)
        }
        repeat(visualLineCount) { builder.append('\n') }
        lineStart = lineEnd + 1
        lineNumber += 1
    }
    return builder.toString()
}

/**
 * 将视口级二维滚动输入分别转发到纵向与横向滚动状态
 *
 * @param verticalState 纵向滚动状态
 * @param horizontalState 横向滚动状态
 * @param horizontalSign 横向方向系数，LTR 为 -1，RTL 为 1
 */
internal class PreviewTwoAxisScrollState(
    private val verticalState: ScrollState,
    private val horizontalState: ScrollState,
    private val horizontalSign: Float = SCROLL_AXIS_INVERT
) : Scrollable2DState {
    private val delegate = Scrollable2DState { delta ->
        val consumedX = consumePreviewAxisDelta(horizontalState, delta.x, horizontalSign)
        val consumedY = consumePreviewAxisDelta(verticalState, delta.y, SCROLL_AXIS_INVERT)
        Offset(consumedX, consumedY)
    }

    override suspend fun scroll(
        scrollPriority: MutatePriority,
        block: suspend Scroll2DScope.() -> Unit
    ) = delegate.scroll(scrollPriority, block)

    override fun dispatchRawDelta(delta: Offset): Offset = delegate.dispatchRawDelta(delta)

    override val isScrollInProgress: Boolean
        get() = delegate.isScrollInProgress ||
            verticalState.isScrollInProgress ||
            horizontalState.isScrollInProgress

    override fun canScroll(offset: Offset): Boolean =
        canScrollPreviewAxis(horizontalState, offset.x * horizontalSign) ||
            canScrollPreviewAxis(verticalState, offset.y * SCROLL_AXIS_INVERT)
}

internal fun consumePreviewAxisDelta(state: ScrollState, rawDelta: Float, sign: Float): Float {
    if (rawDelta == 0f || rawDelta.isNaN()) return 0f
    return state.dispatchRawDelta(rawDelta * sign) * sign
}

internal fun canScrollPreviewAxis(state: ScrollState, signedDelta: Float): Boolean = when {
    signedDelta > 0f -> state.canScrollForward
    signedDelta < 0f -> state.canScrollBackward
    else -> false
}
