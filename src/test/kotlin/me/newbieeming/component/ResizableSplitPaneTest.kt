package me.newbieeming.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResizableSplitPaneTest {

    @Test
    fun `computeSplitWidths preserves default home and app ratios across window resizes`() {
        val widths = listOf(900f, 1280f, 1920f)

        widths.forEach { totalPx ->
            val available = totalPx - 1f
            val home = computeSplitWidths(
                fraction = HOME_DEFAULT_SPLIT_RATIO,
                totalPx = totalPx,
                dividerPx = 1f,
                minLeftPx = 420f,
                minRightPx = 250f
            )
            assertEquals(HOME_DEFAULT_SPLIT_RATIO, home.effectiveFraction, 1e-4f)
            assertEquals(available * HOME_DEFAULT_SPLIT_RATIO, home.leftPx, 1e-3f)
            assertEquals(available, home.leftPx + home.rightPx, 1e-3f)

            val app = computeSplitWidths(
                fraction = APP_DEFAULT_SPLIT_RATIO,
                totalPx = totalPx,
                dividerPx = 1f,
                minLeftPx = 340f,
                minRightPx = 280f
            )
            assertEquals(APP_DEFAULT_SPLIT_RATIO, app.effectiveFraction, 1e-4f)
            assertEquals(available * APP_DEFAULT_SPLIT_RATIO, app.leftPx, 1e-3f)
            assertEquals(available, app.leftPx + app.rightPx, 1e-3f)
        }
    }

    @Test
    fun `clampSplitFraction and computeSplitWidths clamp at minLeftPx and minRightPx`() {
        val totalPx = 1001f
        val dividerPx = 1f
        val minLeftPx = 420f
        val minRightPx = 250f

        val leftClamped = computeSplitWidths(
            fraction = 0.20f,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minLeftPx,
            minRightPx = minRightPx
        )
        assertEquals(420f, leftClamped.leftPx, 1e-3f)
        assertEquals(580f, leftClamped.rightPx, 1e-3f)
        assertEquals(0.42f, leftClamped.effectiveFraction, 1e-4f)
        assertEquals(
            leftClamped.effectiveFraction,
            clampSplitFraction(0.20f, totalPx, dividerPx, minLeftPx, minRightPx),
            1e-4f
        )

        val rightClamped = computeSplitWidths(
            fraction = 0.90f,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minLeftPx,
            minRightPx = minRightPx
        )
        assertEquals(750f, rightClamped.leftPx, 1e-3f)
        assertEquals(250f, rightClamped.rightPx, 1e-3f)
        assertEquals(0.75f, rightClamped.effectiveFraction, 1e-4f)
        assertEquals(
            rightClamped.effectiveFraction,
            clampSplitFraction(0.90f, totalPx, dividerPx, minLeftPx, minRightPx),
            1e-4f
        )
    }

    @Test
    fun `computeSplitWidths splits proportionally without crashing when total width is smaller than minimums`() {
        val tight = computeSplitWidths(
            fraction = HOME_DEFAULT_SPLIT_RATIO,
            totalPx = 501f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertEquals(HOME_DEFAULT_SPLIT_RATIO, tight.effectiveFraction, 1e-4f)
        assertEquals(340f, tight.leftPx, 1e-3f)
        assertEquals(160f, tight.rightPx, 1e-3f)
        assertTrue(tight.leftPx >= 0f && tight.rightPx >= 0f)

        val clampedLowFallback = computeSplitWidths(
            fraction = 0.05f,
            totalPx = 501f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertEquals(0.2f, clampedLowFallback.effectiveFraction, 1e-4f)
        assertEquals(100f, clampedLowFallback.leftPx, 1e-3f)
        assertEquals(400f, clampedLowFallback.rightPx, 1e-3f)

        val clampedHighFallback = computeSplitWidths(
            fraction = 0.95f,
            totalPx = 501f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertEquals(0.8f, clampedHighFallback.effectiveFraction, 1e-4f)
        assertEquals(400f, clampedHighFallback.leftPx, 1e-3f)
        assertEquals(100f, clampedHighFallback.rightPx, 1e-3f)

        val collapsed = computeSplitWidths(
            fraction = 0.65f,
            totalPx = 0f,
            dividerPx = 1f,
            minLeftPx = 340f,
            minRightPx = 280f
        )
        assertEquals(0f, collapsed.leftPx, 1e-4f)
        assertEquals(0f, collapsed.rightPx, 1e-4f)
        assertTrue(collapsed.effectiveFraction.isFinite())
    }

    @Test
    fun `applySplitDragDelta updates accurately in both directions and avoids dead zone at clamp edges`() {
        val totalPx = 1001f
        val dividerPx = 1f
        val minLeftPx = 420f
        val minRightPx = 250f

        val draggedRight = applySplitDragDelta(
            currentFraction = HOME_DEFAULT_SPLIT_RATIO,
            dragDeltaPx = 40f,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minLeftPx,
            minRightPx = minRightPx
        )
        assertEquals(0.72f, draggedRight, 1e-4f)

        val draggedLeft = applySplitDragDelta(
            currentFraction = draggedRight,
            dragDeltaPx = -120f,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minLeftPx,
            minRightPx = minRightPx
        )
        assertEquals(0.60f, draggedLeft, 1e-4f)

        val draggedPastMax = applySplitDragDelta(
            currentFraction = 0.70f,
            dragDeltaPx = 400f,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minLeftPx,
            minRightPx = minRightPx
        )
        assertEquals(0.75f, draggedPastMax, 1e-4f)

        val draggedPastMin = applySplitDragDelta(
            currentFraction = 0.50f,
            dragDeltaPx = -400f,
            totalPx = totalPx,
            dividerPx = dividerPx,
            minLeftPx = minLeftPx,
            minRightPx = minRightPx
        )
        assertEquals(0.42f, draggedPastMin, 1e-4f)

        // Window shrunk while stored fraction was 0.80f (visually clamped to 490px on a 741px window).
        // Dragging left by 10px must move immediately from 490px to 480px with zero dead-zone.
        val offRightClamp = applySplitDragDelta(
            currentFraction = 0.80f,
            dragDeltaPx = -10f,
            totalPx = 741f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertEquals(480f / 740f, offRightClamp, 1e-4f)

        // Visually clamped to 420px on left edge; dragging right by 15px moves immediately to 435px.
        val offLeftClamp = applySplitDragDelta(
            currentFraction = 0.30f,
            dragDeltaPx = 15f,
            totalPx = 741f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertEquals(435f / 740f, offLeftClamp, 1e-4f)
    }

    @Test
    fun `applySplitDragDelta never returns NaN or Infinity on invalid inputs`() {
        val nanFraction = applySplitDragDelta(
            currentFraction = Float.NaN,
            dragDeltaPx = 25f,
            totalPx = 1001f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertTrue(nanFraction.isFinite())
        assertEquals(0.525f, nanFraction, 1e-4f)

        val infDelta = applySplitDragDelta(
            currentFraction = 0.65f,
            dragDeltaPx = Float.POSITIVE_INFINITY,
            totalPx = 1001f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertTrue(infDelta.isFinite())
        assertEquals(0.65f, infDelta, 1e-4f)

        val zeroTotal = applySplitDragDelta(
            currentFraction = 0.65f,
            dragDeltaPx = 30f,
            totalPx = 0f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertTrue(zeroTotal.isFinite())
        assertEquals(0.65f, zeroTotal, 1e-4f)
    }

    @Test
    fun `wide-screen saved fractions preserve exact ratio without fixed-range distortion and clamp cleanly when narrowed`() {
        // On a 1601px wide window, 0.30f yields 480px left (>= 420px min) and 1120px right (>= 250px min).
        val wideHome = computeSplitWidths(
            fraction = 0.30f,
            totalPx = 1601f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertEquals(0.30f, wideHome.effectiveFraction, 1e-4f)
        assertEquals(480f, wideHome.leftPx, 1e-3f)
        assertEquals(1120f, wideHome.rightPx, 1e-3f)

        // When narrowed to 1001px, computeSplitWidths clamps cleanly to minLeftPx = 420px.
        val narrowHome = computeSplitWidths(
            fraction = 0.30f,
            totalPx = 1001f,
            dividerPx = 1f,
            minLeftPx = 420f,
            minRightPx = 250f
        )
        assertEquals(420f, narrowHome.leftPx, 1e-3f)
        assertEquals(580f, narrowHome.rightPx, 1e-3f)
    }
}
