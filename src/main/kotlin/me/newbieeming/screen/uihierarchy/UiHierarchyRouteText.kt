package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
    val contentWidthPx: Int
)

/**
 * 将 route 节点段排布为无空隙行：
 * - 单段宽度超过半行时独占整行，避免类名从中间折断；
 * - 其余连续节点段按当前可用宽度计算最大可容纳列数，行内直接紧贴拼接不补空白；
 * - 不截断任何字符，超出视口宽度的超长行由外层横向滚动展示。
 */
internal fun layoutRouteGrid(
    segments: List<String>,
    widthsPx: List<Int>,
    maxWidthPx: Int
): RouteGridLayout {
    if (segments.isEmpty() || widthsPx.isEmpty()) {
        return RouteGridLayout(emptyList(), 0)
    }
    require(segments.size == widthsPx.size) { "segments and widthsPx must have the same size" }
    val safeMaxWidth = maxWidthPx.coerceAtLeast(1)
    val halfWidth = safeMaxWidth / 2
    val longestSegmentWidth = widthsPx.maxOrNull() ?: 0

    // 超长段独占整行，其余连续短段尝试并排显示。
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
    val maxCandidateCols = multiItemRuns.maxOfOrNull { it.size } ?: 1
    for (cols in maxCandidateCols downTo 2) {
        val fits = multiItemRuns.all { run ->
            run.chunked(cols).all { chunk ->
                chunk.sumOf(widthsPx::get) <= safeMaxWidth
            }
        }
        if (fits) {
            chosenCols = cols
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
            contentWidthPx = longestSegmentWidth
        )
    }

    var maxRowWidth = longestSegmentWidth
    runs.forEach { run ->
        if (run.size == 1) {
            rows += RouteRow(listOf(segments[run.first()]), isFullWidth = true)
        } else {
            run.chunked(chosenCols).forEach { chunk ->
                val rowWidth = chunk.sumOf(widthsPx::get)
                if (rowWidth > maxRowWidth) maxRowWidth = rowWidth
                rows += RouteRow(
                    segments = chunk.map(segments::get),
                    isFullWidth = false
                )
            }
        }
    }
    return RouteGridLayout(
        rows = rows,
        contentWidthPx = maxRowWidth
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
        val layout = remember(segments, segmentWidthsPx, maxWidthPx) {
            layoutRouteGrid(
                segments = segments,
                widthsPx = segmentWidthsPx,
                maxWidthPx = maxWidthPx
            )
        }
        val needsScroll = layout.contentWidthPx > maxWidthPx

        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(horizontalScrollState)
                    .padding(bottom = if (needsScroll) 10.dp else 0.dp)
            ) {
                layout.rows.forEach { row ->
                    Text(
                        text = row.segments.joinToString(""),
                        style = textStyle,
                        maxLines = 1,
                        softWrap = false
                    )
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
