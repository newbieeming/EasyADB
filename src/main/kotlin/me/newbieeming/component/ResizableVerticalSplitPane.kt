package me.newbieeming.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalPointerSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.newbieeming.theme.LocalDesktopTokens
import java.awt.Cursor

private val VERTICAL_DIVIDER_THICKNESS = 1.dp
private val VERTICAL_ACTIVE_THICKNESS = 2.dp
private val VERTICAL_HANDLE_HEIGHT = 9.dp
private val VERTICAL_GRIP_WIDTH = 28.dp
private val VERTICAL_GRIP_HEIGHT = 3.dp
private val VERTICAL_TOOLTIP_ANCHOR_WIDTH = 48.dp

/**
 * 上下分隔面板复用横向分隔器的比例限制与拖拽计算。
 * 上下拖拽只改变顶部面板高度，双击恢复默认比例。
 */
@Composable
internal fun ResizableVerticalSplitPane(
    fraction: Float,
    defaultFraction: Float,
    onFractionChange: (Float) -> Unit,
    onFractionChangeFinished: (Float) -> Unit = {},
    minTopHeight: Dp,
    minBottomHeight: Dp,
    modifier: Modifier = Modifier,
    topContent: @Composable BoxScope.() -> Unit,
    bottomContent: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var isDragging by remember { mutableStateOf(false) }
    val active = isHovered || isDragging
    val resizeCursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR)) }
    val dragHint = uiString("layout.split.dragHint")

    val dividerColor by animateColorAsState(
        targetValue = if (active) tokens.accent else tokens.rule
    )
    val highlightColor by animateColorAsState(
        targetValue = when {
            isDragging -> tokens.accent
            isHovered -> tokens.accent.copy(alpha = 0.72f)
            else -> Color.Transparent
        }
    )
    val gripColor by animateColorAsState(
        targetValue = when {
            isDragging -> tokens.accent
            isHovered -> tokens.accent.copy(alpha = 0.9f)
            else -> Color.Transparent
        }
    )

    BoxWithConstraints(modifier = modifier) {
        val totalPx = with(density) { maxHeight.toPx() }
        val dividerPx = with(density) { VERTICAL_DIVIDER_THICKNESS.toPx() }
        val minTopPx = with(density) { minTopHeight.toPx() }
        val minBottomPx = with(density) { minBottomHeight.toPx() }
        val layout = computeSplitWidths(
            fraction = fraction,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minTopPx,
            minRightPx = minBottomPx
        )
        val topDp = with(density) { layout.leftPx.toDp() }
        val maxHandleOffset = (maxHeight - VERTICAL_HANDLE_HEIGHT).coerceAtLeast(0.dp)
        val handleOffsetY = (topDp - (VERTICAL_HANDLE_HEIGHT - VERTICAL_DIVIDER_THICKNESS) / 2)
            .coerceIn(0.dp, maxHandleOffset)
        val handleLayoutY = remember { floatArrayOf(with(density) { handleOffsetY.toPx() }) }

        val currentFraction by rememberUpdatedState(fraction)
        val currentDefaultFraction by rememberUpdatedState(defaultFraction)
        val currentTotalPx by rememberUpdatedState(totalPx)
        val currentDividerPx by rememberUpdatedState(dividerPx)
        val currentMinTopPx by rememberUpdatedState(minTopPx)
        val currentMinBottomPx by rememberUpdatedState(minBottomPx)
        val currentOnFractionChange by rememberUpdatedState(onFractionChange)
        val currentOnFractionChangeFinished by rememberUpdatedState(onFractionChangeFinished)

        Box(
            modifier = Modifier.fillMaxSize().then(
                if (isDragging) {
                    Modifier.pointerHoverIcon(resizeCursor, overrideDescendants = true)
                } else {
                    Modifier
                }
            )
        ) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.height(topDp).fillMaxWidth(), content = topContent)
                Box(Modifier.height(VERTICAL_DIVIDER_THICKNESS).fillMaxWidth().background(dividerColor))
                Box(Modifier.weight(1f).fillMaxWidth(), content = bottomContent)
            }

            Box(
                modifier = Modifier
                    .offset(y = handleOffsetY)
                    .onGloballyPositioned { handleLayoutY[0] = it.positionInParent().y }
                    .fillMaxWidth()
                    .height(VERTICAL_HANDLE_HEIGHT)
                    .hoverable(interactionSource = interactionSource)
                    .pointerHoverIcon(resizeCursor)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                val resetFraction = currentDefaultFraction
                                currentOnFractionChange(resetFraction)
                                currentOnFractionChangeFinished(resetFraction)
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startFraction = currentFraction
                            val startParentY = handleLayoutY[0] + down.position.y
                            var latestFraction = startFraction
                            var didDrag = false
                            val drag = awaitVerticalPointerSlopOrCancellation(down.id, down.type) { change, _ ->
                                change.consume()
                                isDragging = true
                                val delta = handleLayoutY[0] + change.position.y - startParentY
                                latestFraction = applySplitDragDelta(
                                    currentFraction = startFraction,
                                    dragDeltaPx = delta,
                                    totalPx = currentTotalPx,
                                    dividerPx = currentDividerPx,
                                    minLeftPx = currentMinTopPx,
                                    minRightPx = currentMinBottomPx
                                )
                                didDrag = true
                                currentOnFractionChange(latestFraction)
                            }
                            if (drag != null) {
                                try {
                                    verticalDrag(drag.id) { change ->
                                        change.consume()
                                        val delta = handleLayoutY[0] + change.position.y - startParentY
                                        val updated = applySplitDragDelta(
                                            currentFraction = startFraction,
                                            dragDeltaPx = delta,
                                            totalPx = currentTotalPx,
                                            dividerPx = currentDividerPx,
                                            minLeftPx = currentMinTopPx,
                                            minRightPx = currentMinBottomPx
                                        )
                                        didDrag = true
                                        latestFraction = updated
                                        currentOnFractionChange(updated)
                                    }
                                } finally {
                                    isDragging = false
                                    if (didDrag) currentOnFractionChangeFinished(latestFraction)
                                }
                            } else if (isDragging) {
                                isDragging = false
                                if (didDrag) currentOnFractionChangeFinished(latestFraction)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (active || highlightColor.alpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(VERTICAL_ACTIVE_THICKNESS)
                            .background(highlightColor)
                    )
                }
                if (!isDragging) {
                    DesktopTooltip(text = dragHint) {
                        Box(
                            modifier = Modifier
                                .width(VERTICAL_TOOLTIP_ANCHOR_WIDTH)
                                .height(VERTICAL_HANDLE_HEIGHT),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active || gripColor.alpha > 0.01f) {
                                HorizontalGripPill(gripColor)
                            }
                        }
                    }
                } else {
                    HorizontalGripPill(gripColor)
                }
            }
        }
    }
}

@Composable
private fun HorizontalGripPill(color: Color) {
    Box(
        modifier = Modifier
            .width(VERTICAL_GRIP_WIDTH)
            .height(VERTICAL_GRIP_HEIGHT)
            .clip(CircleShape)
            .background(color)
    )
}
