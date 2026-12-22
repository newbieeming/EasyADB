package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.theme.LocalDesktopTokens

internal data class RouteRow(
    val segments: List<String>,
    val isFullWidth: Boolean
)

internal data class RouteGridLayout(
    val rows: List<RouteRow>,
    val columnWidthsPx: List<Int>,
    val contentWidthPx: Int
)

/**
 * 将 route 节点段排布为对齐行：
 * - 单段宽度超过半行（或无法与邻居同列放下）时独占整行，避免类名从中间折断；
 * - 其余连续节点段按最大可容纳列数分列排布，并以每列最大宽度统一对齐 `/`；
 * - 不截断任何字符，超出视口宽度的超长行由外层横向滚动展示。
 */
internal fun layoutRouteGrid(
    segments: List<String>,
    widthsPx: List<Int>,
    maxWidthPx: Int,
    columnGapPx: Int
): RouteGridLayout {
    if (segments.isEmpty() || widthsPx.isEmpty()) {
        return RouteGridLayout(emptyList(), emptyList(), 0)
    }
    require(segments.size == widthsPx.size) { "segments and widthsPx must have the same size" }
    val safeMaxWidth = maxWidthPx.coerceAtLeast(1)
    val safeGap = columnGapPx.coerceAtLeast(0)
    val halfWidth = safeMaxWidth / 2
    val longestSegmentWidth = widthsPx.maxOrNull() ?: 0

    // 按超长段切分，超长段独占整行且不参与普通列的宽度计算。
    val isWide = BooleanArray(segments.size) { index ->
        widthsPx[index] > halfWidth
    }

    val runs = mutableListOf<List<Int>>()
    var currentRun = mutableListOf<Int>()
    for (index in segments.indices) {
        if (isWide[index]) {
            if (currentRun.isNotEmpty()) {
                runs += currentRun
                currentRun = mutableListOf()
            }
            runs += listOf(index)
        } else {
            currentRun += index
        }
    }
    if (currentRun.isNotEmpty()) {
        runs += currentRun
    }

    val multiItemRuns = runs.filter { it.size >= 2 }
    var chosenCols = 1
    var chosenColWidths = listOf(0)
    val maxCandidateCols = multiItemRuns.maxOfOrNull { it.size } ?: 1
    for (cols in maxCandidateCols downTo 2) {
        val colWidths = IntArray(cols)
        multiItemRuns.forEach { run ->
            run.forEachIndexed { pos, segIndex ->
                val col = pos % cols
                if (widthsPx[segIndex] > colWidths[col]) {
                    colWidths[col] = widthsPx[segIndex]
                }
            }
        }
        val totalWidth = colWidths.sum() + safeGap * (cols - 1)
        if (totalWidth <= safeMaxWidth) {
            chosenCols = cols
            chosenColWidths = colWidths.toList()
            break
        }
    }

    val rows = mutableListOf<RouteRow>()
    if (chosenCols <= 1) {
        segments.forEach { segment ->
            rows += RouteRow(listOf(segment), isFullWidth = true)
        }
        return RouteGridLayout(
            rows = rows,
            columnWidthsPx = emptyList(),
            contentWidthPx = longestSegmentWidth
        )
    }

    runs.forEach { run ->
        if (run.size == 1) {
            rows += RouteRow(listOf(segments[run.first()]), isFullWidth = true)
        } else {
            run.chunked(chosenCols).forEach { chunk ->
                rows += RouteRow(
                    segments = chunk.map(segments::get),
                    isFullWidth = false
                )
            }
        }
    }
    val alignedRowWidth = chosenColWidths.sum() + safeGap * (chosenCols - 1)
    return RouteGridLayout(
        rows = rows,
        columnWidthsPx = chosenColWidths,
        contentWidthPx = maxOf(alignedRowWidth, longestSegmentWidth)
    )
}

@Composable
internal fun UiHierarchyRouteText(
    segments: List<String>,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val horizontalScrollState = rememberScrollState()
    val textStyle = remember(tokens.ink) {
        TextStyle(
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontFamily = FontFamily.Monospace,
            color = tokens.ink
        )
    }
    val columnGapPx = 0
    val segmentWidthsPx = remember(segments, textStyle) {
        segments.map { segment ->
            textMeasurer.measure(
                text = segment,
                style = textStyle,
                softWrap = false,
                maxLines = 1
            ).size.width
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = with(density) { maxWidth.roundToPx() }
        val layout = remember(segments, segmentWidthsPx, maxWidthPx, columnGapPx) {
            layoutRouteGrid(
                segments = segments,
                widthsPx = segmentWidthsPx,
                maxWidthPx = maxWidthPx,
                columnGapPx = columnGapPx
            )
        }
        val needsScroll = layout.contentWidthPx > maxWidthPx
        val contentWidthDp = with(density) { layout.contentWidthPx.toDp() }

        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(horizontalScrollState)
                    .padding(bottom = if (needsScroll) 10.dp else 0.dp)
            ) {
                layout.rows.forEach { row ->
                    if (row.isFullWidth) {
                        Text(
                            text = row.segments.first(),
                            style = textStyle,
                            maxLines = 1,
                            softWrap = false
                        )
                    } else {
                        Row(modifier = Modifier.width(contentWidthDp)) {
                            row.segments.forEachIndexed { colIndex, segment ->
                                val modifierForCell = if (colIndex < row.segments.lastIndex) {
                                    val cellWidthDp = with(density) {
                                        layout.columnWidthsPx[colIndex].toDp()
                                    }
                                    Modifier.width(cellWidthDp)
                                } else {
                                    Modifier
                                }
                                Text(
                                    text = segment,
                                    style = textStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = modifierForCell
                                )
                            }
                        }
                    }
                }
            }
            if (needsScroll) {
                HorizontalScrollbar(
                    adapter = rememberScrollbarAdapter(horizontalScrollState),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                )
            }
        }
    }
}
