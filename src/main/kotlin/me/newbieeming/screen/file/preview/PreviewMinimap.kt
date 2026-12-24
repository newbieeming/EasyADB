package me.newbieeming.screen.file.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import kotlin.math.roundToInt

internal const val MINIMAP_WIDTH_DP = 84
private const val MINIMAP_LINE_HEIGHT_DP = 2
private const val MINIMAP_LINE_GAP_DP = 1
private const val MINIMAP_GAP_RATIO = 1f / 3f
private const val MINIMAP_MIN_VIEWPORT_HEIGHT_DP = 8
private const val MINIMAP_CURSOR_ALPHA = 0.45f
private const val MINIMAP_SELECTION_ALPHA = 0.28f
private const val MINIMAP_VIEWPORT_FILL_ALPHA = 0.05f
private const val MINIMAP_VIEWPORT_STROKE_ALPHA = 0.32f
private const val MINIMAP_TOKEN_ALPHA = 0.78f
private const val MINIMAP_PLAIN_ALPHA = 0.34f
private const val MINIMAP_FIND_MARK_WIDTH_DP = 3
private const val MINIMAP_FIND_MARK_HEIGHT_DP = 2
private const val MINIMAP_FIND_MARK_ALPHA = 0.45f

internal data class MinimapViewport(
    val top: Float,
    val height: Float
)

/**
 * 统一绘制与拖动使用的缩略图视口比例，避免最小高度生效时滑块提前停下或点击跳动
 *
 * @param contentHeight 缩略图内容区域高度
 * @param viewportSize 正文纵向视口高度
 * @param maxValue 正文最大滚动值
 * @param scrollValue 当前正文滚动值
 * @param minHeightPx 视口指示块最小高度
 * @return 视口位置与高度，不可滚动时返回 null
 */
internal fun calculateMinimapViewport(
    contentHeight: Float,
    viewportSize: Int,
    maxValue: Int,
    scrollValue: Int,
    minHeightPx: Float
): MinimapViewport? {
    if (maxValue <= 0 || viewportSize <= 0 || contentHeight <= 0f) return null
    val totalHeight = maxValue + viewportSize
    val minHeight = minHeightPx.coerceAtMost(contentHeight)
    val height = (contentHeight * viewportSize / totalHeight)
        .coerceAtLeast(minHeight)
        .coerceAtMost(contentHeight)
    val maxTop = (contentHeight - height).coerceAtLeast(0f)
    val top = (maxTop * scrollValue.toFloat() / maxValue.toFloat()).coerceIn(0f, maxTop)
    return MinimapViewport(top, height)
}

/**
 * 计算可拖拽缩略图内容高度，当正文因自动换行可滚动时确保至少有可拖动区间
 */
internal fun resolveInteractiveMinimapHeight(
    totalLines: Int,
    viewportHeightPx: Float,
    naturalPitchPx: Float,
    maxValue: Int,
    minViewportHeightPx: Float
): Float {
    val natural = minimapContentHeight(totalLines, viewportHeightPx, naturalPitchPx)
    if (maxValue <= 0) return natural
    val minTrackHeight = (minViewportHeightPx * 2f).coerceAtMost(viewportHeightPx.coerceAtLeast(0f))
    return natural.coerceAtLeast(minTrackHeight)
}

/**
 * 渲染分层代码缩略图（静态代码图形层与动态视口/选区/搜索层分离）
 *
 * @param lines 均匀采样后的缩略图行数据
 * @param totalLineCount 文本总逻辑行数
 * @param syntaxColors 语法颜色
 * @param verticalState 正文纵向滚动状态
 * @param selectedLineRange 当前选区行号范围
 * @param collapsedSelection 是否为折叠光标
 * @param findMatchLines 查找匹配行号
 * @param activeFindIndex 当前查找匹配索引
 * @param modifier 布局修饰
 */
@Composable
internal fun PreviewMinimap(
    lines: List<PreviewMinimapLine>,
    totalLineCount: Int,
    syntaxColors: PreviewSyntaxColors,
    verticalState: ScrollState,
    selectedLineRange: IntRange?,
    collapsedSelection: Boolean,
    findMatchLines: List<Int>,
    activeFindIndex: Int,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val maxColumns = remember(lines) { lines.maxOfOrNull { it.columnCount }?.coerceAtLeast(1) ?: 1 }
    val naturalPitchPx = with(density) { (MINIMAP_LINE_HEIGHT_DP + MINIMAP_LINE_GAP_DP).dp.toPx() }
    val minViewportHeightPx = with(density) { MINIMAP_MIN_VIEWPORT_HEIGHT_DP.dp.toPx() }
    val scrollable = verticalState.maxValue > 0
    val paddingModifier = Modifier
        .fillMaxSize()
        .padding(horizontal = PREVIEW_STANDARD_GAP_DP.dp, vertical = PREVIEW_COMPACT_GAP_DP.dp)
    Box(
        modifier
            .background(tokens.panel)
            .pointerHoverIcon(if (scrollable) PointerIcon.Hand else PointerIcon.Default)
    ) {
        // Static code line layer stays cached while user scrolls
        Canvas(modifier = paddingModifier) {
            val contentHeight = resolveInteractiveMinimapHeight(
                totalLines = totalLineCount,
                viewportHeightPx = size.height,
                naturalPitchPx = naturalPitchPx,
                maxValue = verticalState.maxValue,
                minViewportHeightPx = minViewportHeightPx
            )
            drawMinimapLines(lines, totalLineCount, maxColumns, contentHeight, syntaxColors, tokens)
        }
        // Dynamic overlay layer redraws selection, find marks and viewport frame
        Canvas(
            modifier = paddingModifier.pointerInput(
                verticalState.maxValue,
                totalLineCount,
                naturalPitchPx,
                minViewportHeightPx
            ) {
                handleMinimapDrag(verticalState, totalLineCount, naturalPitchPx, minViewportHeightPx)
            }
        ) {
            val contentHeight = resolveInteractiveMinimapHeight(
                totalLines = totalLineCount,
                viewportHeightPx = size.height,
                naturalPitchPx = naturalPitchPx,
                maxValue = verticalState.maxValue,
                minViewportHeightPx = minViewportHeightPx
            )
            drawMinimapSelection(selectedLineRange, totalLineCount, contentHeight, collapsedSelection, tokens)
            drawMinimapViewportFill(verticalState, contentHeight, minViewportHeightPx, tokens)
            drawMinimapFindMatches(findMatchLines, activeFindIndex, totalLineCount, contentHeight, tokens)
            drawMinimapViewportStroke(verticalState, contentHeight, minViewportHeightPx, tokens)
        }
    }
}

private suspend fun PointerInputScope.handleMinimapDrag(
    verticalState: ScrollState,
    totalLineCount: Int,
    naturalPitchPx: Float,
    minViewportHeightPx: Float
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (verticalState.maxValue <= 0) return@awaitEachGesture
        val contentHeight = resolveInteractiveMinimapHeight(
            totalLines = totalLineCount,
            viewportHeightPx = size.height.toFloat(),
            naturalPitchPx = naturalPitchPx,
            maxValue = verticalState.maxValue,
            minViewportHeightPx = minViewportHeightPx
        )
        val viewport = calculateMinimapViewport(
            contentHeight = contentHeight,
            viewportSize = verticalState.viewportSize,
            maxValue = verticalState.maxValue,
            scrollValue = verticalState.value,
            minHeightPx = minViewportHeightPx
        ) ?: return@awaitEachGesture
        val downY = down.position.y.coerceIn(0f, contentHeight)
        val grabOffsetY = if (downY in viewport.top..(viewport.top + viewport.height)) {
            downY - viewport.top
        } else {
            viewport.height / 2f
        }
        scrollMinimapTo(verticalState, downY, contentHeight, viewport.height, grabOffsetY)
        down.consume()
        dragMinimap(down, verticalState, contentHeight, viewport.height, grabOffsetY)
    }
}

private suspend fun AwaitPointerEventScope.dragMinimap(
    down: PointerInputChange,
    verticalState: ScrollState,
    contentHeight: Float,
    viewportHeight: Float,
    grabOffsetY: Float
) {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: break
        if (!change.pressed) break
        val y = change.position.y.coerceIn(0f, contentHeight)
        scrollMinimapTo(verticalState, y, contentHeight, viewportHeight, grabOffsetY)
        change.consume()
    }
}

private fun DrawScope.drawMinimapSelection(
    selectedLineRange: IntRange?,
    totalLineCount: Int,
    contentHeight: Float,
    collapsedSelection: Boolean,
    tokens: DesktopTokens
) {
    if (selectedLineRange == null || totalLineCount <= 0 || contentHeight <= 0f) return
    val pitch = contentHeight / totalLineCount
    val firstLine = selectedLineRange.first.coerceIn(0, totalLineCount - 1)
    val lastExclusive = (selectedLineRange.last + 1).coerceIn(firstLine + 1, totalLineCount)
    val top = (pitch * firstLine).coerceIn(0f, contentHeight)
    val minHeight = MINIMAP_LINE_HEIGHT_DP.dp.toPx().coerceAtMost(contentHeight)
    val height = (pitch * (lastExclusive - firstLine)).coerceAtLeast(minHeight).coerceAtMost(contentHeight - top)
    if (height <= 0f) return
    val color = if (collapsedSelection) {
        tokens.accentSoft.copy(alpha = MINIMAP_CURSOR_ALPHA)
    } else {
        tokens.accent.copy(alpha = MINIMAP_SELECTION_ALPHA)
    }
    drawRect(color = color, topLeft = Offset(0f, top), size = Size(size.width, height))
}

private fun DrawScope.drawMinimapViewportFill(
    verticalState: ScrollState,
    contentHeight: Float,
    minHeightPx: Float,
    tokens: DesktopTokens
) {
    val viewport = calculateMinimapViewport(
        contentHeight, verticalState.viewportSize, verticalState.maxValue, verticalState.value, minHeightPx
    ) ?: return
    drawRect(
        color = tokens.ink.copy(alpha = MINIMAP_VIEWPORT_FILL_ALPHA),
        topLeft = Offset(0f, viewport.top),
        size = Size(size.width, viewport.height)
    )
}

private fun DrawScope.drawMinimapLines(
    lines: List<PreviewMinimapLine>,
    totalLineCount: Int,
    maxColumns: Int,
    contentHeight: Float,
    syntaxColors: PreviewSyntaxColors,
    tokens: DesktopTokens
) {
    if (lines.isEmpty() || totalLineCount <= 0 || contentHeight <= 0f) return
    val pitch = contentHeight / lines.size
    val gap = minOf(MINIMAP_LINE_GAP_DP.dp.toPx(), pitch * MINIMAP_GAP_RATIO)
    val barHeight = minOf(MINIMAP_LINE_HEIGHT_DP.dp.toPx(), (pitch - gap).coerceAtLeast(0.5f))
    val denominator = (totalLineCount - 1).coerceAtLeast(1)
    for (line in lines) {
        val y = if (totalLineCount == 1) 0f else {
            (contentHeight - barHeight).coerceAtLeast(0f) * line.originalLineIndex.toFloat() / denominator
        }
        for (segment in line.segments) {
            val startFraction = segment.startColumn.toFloat() / maxColumns
            val endFraction = segment.endColumn.toFloat() / maxColumns
            val x = size.width * startFraction
            val width = size.width * (endFraction - startFraction)
            if (width <= 0f) continue
            drawRect(
                color = minimapTokenColor(segment.kind, syntaxColors, tokens),
                topLeft = Offset(x, y),
                size = Size(width, barHeight)
            )
        }
    }
}

private fun DrawScope.drawMinimapFindMatches(
    matchLines: List<Int>,
    activeFindIndex: Int,
    totalLineCount: Int,
    contentHeight: Float,
    tokens: DesktopTokens
) {
    if (matchLines.isEmpty() || totalLineCount <= 0 || contentHeight <= 0f) return
    val markWidth = MINIMAP_FIND_MARK_WIDTH_DP.dp.toPx()
    val markHeight = MINIMAP_FIND_MARK_HEIGHT_DP.dp.toPx()
    matchLines.forEachIndexed { index, line ->
        val lineFraction = line.coerceIn(0, totalLineCount - 1).toFloat() / totalLineCount
        val color = if (index == activeFindIndex) tokens.accent else tokens.accent.copy(alpha = MINIMAP_FIND_MARK_ALPHA)
        drawRect(
            color = color,
            topLeft = Offset(size.width - markWidth, contentHeight * lineFraction),
            size = Size(markWidth, markHeight)
        )
    }
}

private fun DrawScope.drawMinimapViewportStroke(
    verticalState: ScrollState,
    contentHeight: Float,
    minHeightPx: Float,
    tokens: DesktopTokens
) {
    val viewport = calculateMinimapViewport(
        contentHeight, verticalState.viewportSize, verticalState.maxValue, verticalState.value, minHeightPx
    ) ?: return
    drawRect(
        color = tokens.muted.copy(alpha = MINIMAP_VIEWPORT_STROKE_ALPHA),
        topLeft = Offset(0f, viewport.top),
        size = Size(size.width, viewport.height),
        style = Stroke(width = PREVIEW_HAIRLINE_DP.dp.toPx())
    )
}

private fun minimapTokenColor(
    kind: PreviewMinimapTokenKind,
    syntaxColors: PreviewSyntaxColors,
    tokens: DesktopTokens
): Color = when (kind) {
    PreviewMinimapTokenKind.Key -> syntaxColors.key.copy(alpha = MINIMAP_TOKEN_ALPHA)
    PreviewMinimapTokenKind.String -> syntaxColors.string.copy(alpha = MINIMAP_TOKEN_ALPHA)
    PreviewMinimapTokenKind.Number -> syntaxColors.number.copy(alpha = MINIMAP_TOKEN_ALPHA)
    PreviewMinimapTokenKind.Comment -> syntaxColors.comment.copy(alpha = MINIMAP_TOKEN_ALPHA)
    PreviewMinimapTokenKind.Punctuation -> syntaxColors.punctuation.copy(alpha = MINIMAP_TOKEN_ALPHA)
    PreviewMinimapTokenKind.Plain -> tokens.muted.copy(alpha = MINIMAP_PLAIN_ALPHA)
}

private fun scrollMinimapTo(
    verticalState: ScrollState,
    y: Float,
    contentHeight: Float,
    viewportHeight: Float,
    grabOffsetY: Float
) {
    val maxValue = verticalState.maxValue
    if (maxValue <= 0) return
    val maxTop = (contentHeight - viewportHeight).coerceAtLeast(0f)
    if (maxTop <= 0f) return
    val targetTop = (y - grabOffsetY).coerceIn(0f, maxTop)
    val target = (targetTop / maxTop * maxValue).roundToInt().coerceIn(0, maxValue)
    val delta = target - verticalState.value
    if (delta != 0) verticalState.dispatchRawDelta(delta.toFloat())
}
