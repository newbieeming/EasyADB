package me.newbieeming.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalPointerSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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

internal const val HOME_DEFAULT_SPLIT_RATIO = 0.68f
internal const val APP_DEFAULT_SPLIT_RATIO = 0.65f
internal const val UI_HIERARCHY_DEFAULT_SPLIT_RATIO = 0.48f
internal const val UI_HIERARCHY_DEFAULT_LEFT_VERTICAL_SPLIT_RATIO = 0.43f

private const val FALLBACK_MIN_FRACTION = 0.2f
private const val FALLBACK_MAX_FRACTION = 0.8f
private val DIVIDER_THICKNESS = 1.dp
private val ACTIVE_DIVIDER_THICKNESS = 2.dp
private val HANDLE_HIT_WIDTH = 9.dp
private val GRIP_PILL_WIDTH = 3.dp
private val GRIP_PILL_HEIGHT = 28.dp
private val TOOLTIP_ANCHOR_HEIGHT = 48.dp

private class FloatRef(var value: Float)

internal data class SplitLayoutWidths(
    val leftPx: Float,
    val rightPx: Float,
    val effectiveFraction: Float
)

internal fun clampSplitFraction(
    fraction: Float,
    totalPx: Float,
    dividerPx: Float,
    minLeftPx: Float,
    minRightPx: Float
): Float {
    val safeFraction = if (fraction.isFinite()) fraction else 0.5f
    val safeTotal = totalPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeDivider = dividerPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val available = (safeTotal - safeDivider).coerceAtLeast(0f)
    val safeMinLeft = minLeftPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeMinRight = minRightPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f

    if (available <= safeMinLeft + safeMinRight) {
        return safeFraction.coerceIn(FALLBACK_MIN_FRACTION, FALLBACK_MAX_FRACTION)
    }
    val minFraction = (safeMinLeft / available).coerceIn(0f, 1f)
    val maxFraction = ((available - safeMinRight) / available).coerceIn(minFraction, 1f)
    return safeFraction.coerceIn(minFraction, maxFraction)
}

internal fun computeSplitWidths(
    fraction: Float,
    totalPx: Float,
    dividerPx: Float,
    minLeftPx: Float,
    minRightPx: Float
): SplitLayoutWidths {
    val safeTotal = totalPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeDivider = dividerPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val available = (safeTotal - safeDivider).coerceAtLeast(0f)
    val safeMinLeft = minLeftPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeMinRight = minRightPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f

    val effectiveFraction = clampSplitFraction(
        fraction = fraction,
        totalPx = safeTotal,
        dividerPx = safeDivider,
        minLeftPx = safeMinLeft,
        minRightPx = safeMinRight
    )
    if (available <= 0f) {
        return SplitLayoutWidths(
            leftPx = 0f,
            rightPx = 0f,
            effectiveFraction = effectiveFraction
        )
    }

    val leftPx = if (available > safeMinLeft + safeMinRight) {
        (available * effectiveFraction).coerceIn(safeMinLeft, available - safeMinRight)
    } else {
        (available * effectiveFraction).coerceIn(0f, available)
    }
    val rightPx = (available - leftPx).coerceAtLeast(0f)
    return SplitLayoutWidths(
        leftPx = leftPx,
        rightPx = rightPx,
        effectiveFraction = effectiveFraction
    )
}

internal fun applySplitDragDelta(
    currentFraction: Float,
    dragDeltaPx: Float,
    totalPx: Float,
    dividerPx: Float,
    minLeftPx: Float,
    minRightPx: Float
): Float {
    val safeTotal = totalPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeDivider = dividerPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val available = (safeTotal - safeDivider).coerceAtLeast(0f)
    val safeMinLeft = minLeftPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeMinRight = minRightPx.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeDelta = dragDeltaPx.takeIf { it.isFinite() } ?: 0f

    val currentWidths = computeSplitWidths(
        fraction = currentFraction,
        totalPx = safeTotal,
        dividerPx = safeDivider,
        minLeftPx = safeMinLeft,
        minRightPx = safeMinRight
    )
    if (available <= 0f) {
        return currentWidths.effectiveFraction
    }

    val targetLeftPx = if (available > safeMinLeft + safeMinRight) {
        (currentWidths.leftPx + safeDelta).coerceIn(safeMinLeft, available - safeMinRight)
    } else {
        (currentWidths.leftPx + safeDelta).coerceIn(
            available * FALLBACK_MIN_FRACTION,
            available * FALLBACK_MAX_FRACTION
        )
    }
    return clampSplitFraction(
        fraction = targetLeftPx / available,
        totalPx = safeTotal,
        dividerPx = safeDivider,
        minLeftPx = safeMinLeft,
        minRightPx = safeMinRight
    )
}

@Composable
internal fun ResizableHorizontalSplitPane(
    fraction: Float,
    defaultFraction: Float,
    onFractionChange: (Float) -> Unit,
    onFractionChangeFinished: (Float) -> Unit = {},
    minLeftWidth: Dp,
    minRightWidth: Dp,
    modifier: Modifier = Modifier,
    leftContent: @Composable BoxScope.() -> Unit,
    rightContent: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var isDragging by remember { mutableStateOf(false) }
    val active = isHovered || isDragging
    val resizeCursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)) }
    val dragHint = uiString("layout.split.dragHint")

    val dividerLineColor by animateColorAsState(
        targetValue = if (active) tokens.accent else tokens.rule
    )
    val activeHighlightColor by animateColorAsState(
        targetValue = when {
            isDragging -> tokens.accent
            isHovered -> tokens.accent.copy(alpha = 0.72f)
            else -> Color.Transparent
        }
    )
    val gripPillColor by animateColorAsState(
        targetValue = when {
            isDragging -> tokens.accent
            isHovered -> tokens.accent.copy(alpha = 0.9f)
            else -> Color.Transparent
        }
    )

    BoxWithConstraints(modifier = modifier) {
        val totalPx = with(density) { maxWidth.toPx() }
        val dividerPx = with(density) { DIVIDER_THICKNESS.toPx() }
        val minLeftPx = with(density) { minLeftWidth.toPx() }
        val minRightPx = with(density) { minRightWidth.toPx() }
        val widths = computeSplitWidths(
            fraction = fraction,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minLeftPx,
            minRightPx = minRightPx
        )
        val leftDp = with(density) { widths.leftPx.toDp() }
        val maxHandleOffset = (maxWidth - HANDLE_HIT_WIDTH).coerceAtLeast(0.dp)
        val handleOffsetX = (leftDp - (HANDLE_HIT_WIDTH - DIVIDER_THICKNESS) / 2)
            .coerceIn(0.dp, maxHandleOffset)
        val handleLayoutXRef = remember { FloatRef(with(density) { handleOffsetX.toPx() }) }

        val currentFraction by rememberUpdatedState(fraction)
        val currentDefaultFraction by rememberUpdatedState(defaultFraction)
        val currentTotalPx by rememberUpdatedState(totalPx)
        val currentDividerPx by rememberUpdatedState(dividerPx)
        val currentMinLeftPx by rememberUpdatedState(minLeftPx)
        val currentMinRightPx by rememberUpdatedState(minRightPx)
        val currentOnFractionChange by rememberUpdatedState(onFractionChange)
        val currentOnFractionChangeFinished by rememberUpdatedState(onFractionChangeFinished)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isDragging) {
                        Modifier.pointerHoverIcon(resizeCursor, overrideDescendants = true)
                    } else {
                        Modifier
                    }
                )
        ) {
            Row(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier.width(leftDp).fillMaxHeight(),
                    content = leftContent
                )
                Box(
                    modifier = Modifier
                        .width(DIVIDER_THICKNESS)
                        .fillMaxHeight()
                        .background(dividerLineColor)
                )
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    content = rightContent
                )
            }

            Box(
                modifier = Modifier
                    .offset(x = handleOffsetX)
                    .onGloballyPositioned { handleLayoutXRef.value = it.positionInParent().x }
                    .width(HANDLE_HIT_WIDTH)
                    .fillMaxHeight()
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
                            val startParentX = handleLayoutXRef.value + down.position.x
                            var latestFraction = startFraction
                            var didDrag = false
                            val drag = awaitHorizontalPointerSlopOrCancellation(down.id, down.type) { change, _ ->
                                change.consume()
                                isDragging = true
                                val totalDelta = (handleLayoutXRef.value + change.position.x) - startParentX
                                latestFraction = applySplitDragDelta(
                                    currentFraction = startFraction,
                                    dragDeltaPx = totalDelta,
                                    totalPx = currentTotalPx,
                                    dividerPx = currentDividerPx,
                                    minLeftPx = currentMinLeftPx,
                                    minRightPx = currentMinRightPx
                                )
                                didDrag = true
                                currentOnFractionChange(latestFraction)
                            }
                            if (drag != null) {
                                try {
                                    horizontalDrag(drag.id) { change ->
                                        change.consume()
                                        val totalDelta = (handleLayoutXRef.value + change.position.x) - startParentX
                                        val updated = applySplitDragDelta(
                                            currentFraction = startFraction,
                                            dragDeltaPx = totalDelta,
                                            totalPx = currentTotalPx,
                                            dividerPx = currentDividerPx,
                                            minLeftPx = currentMinLeftPx,
                                            minRightPx = currentMinRightPx
                                        )
                                        didDrag = true
                                        latestFraction = updated
                                        currentOnFractionChange(updated)
                                    }
                                } finally {
                                    isDragging = false
                                    if (didDrag) {
                                        currentOnFractionChangeFinished(latestFraction)
                                    }
                                }
                            } else if (isDragging) {
                                isDragging = false
                                if (didDrag) {
                                    currentOnFractionChangeFinished(latestFraction)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (active || activeHighlightColor.alpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .width(ACTIVE_DIVIDER_THICKNESS)
                            .fillMaxHeight()
                            .background(activeHighlightColor)
                    )
                }

                val showGripPill = active || gripPillColor.alpha > 0.01f
                if (!isDragging) {
                    DesktopTooltip(text = dragHint) {
                        Box(
                            modifier = Modifier
                                .width(HANDLE_HIT_WIDTH)
                                .height(TOOLTIP_ANCHOR_HEIGHT),
                            contentAlignment = Alignment.Center
                        ) {
                            if (showGripPill) {
                                DividerGripPill(color = gripPillColor)
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .width(HANDLE_HIT_WIDTH)
                            .height(TOOLTIP_ANCHOR_HEIGHT),
                        contentAlignment = Alignment.Center
                    ) {
                        DividerGripPill(color = gripPillColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun DividerGripPill(color: Color) {
    Box(
        modifier = Modifier
            .width(GRIP_PILL_WIDTH)
            .height(GRIP_PILL_HEIGHT)
            .clip(CircleShape)
            .background(color)
    )
}
