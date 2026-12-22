package me.newbieeming.screen.uihierarchy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UiHierarchyRouteLayoutTest {
    @Test
    fun `pairs short segments and keeps long segments intact on full width rows`() {
        val segments = listOf(
            "/com.android.internal.policy.DecorView[0]",
            "/android.widget.LinearLayout[0]",
            "/android.widget.FrameLayout[0]",
            "/com.txznet.plugin.smarthandy.ui.servicehall.ServiceHallMainView[0]",
            "/android.widget.RelativeLayout[1]",
            "/com.txznet.plugin.smarthandy.ui.servicehall.widget.HallHeaderView[0]",
            "/android.widget.LinearLayout[0]",
            "/android.widget.TextView[2]"
        )
        val widths = listOf(328, 248, 240, 536, 264, 560, 248, 216)
        val layout = layoutRouteGrid(
            segments = segments,
            widthsPx = widths,
            maxWidthPx = 520,
            columnGapPx = 0
        )

        assertEquals(6, layout.rows.size)
        assertTrue(layout.rows[0].isFullWidth)
        assertEquals(listOf(segments[1], segments[2]), layout.rows[1].segments)
        assertTrue(layout.rows[2].isFullWidth)
        assertTrue(layout.rows[3].isFullWidth)
        assertTrue(layout.rows[4].isFullWidth)
        assertEquals(listOf(segments[6], segments[7]), layout.rows[5].segments)
        assertEquals(listOf(248, 240), layout.columnWidthsPx)
        assertEquals(560, layout.contentWidthPx)
    }

    @Test
    fun `allows more than two columns when divider leaves enough space`() {
        val segments = listOf(
            "/android.widget.FrameLayout[0]",
            "/android.widget.LinearLayout[0]",
            "/android.widget.FrameLayout[1]",
            "/android.widget.TextView[2]"
        )
        val widths = listOf(220, 230, 220, 190)
        val layout = layoutRouteGrid(
            segments = segments,
            widthsPx = widths,
            maxWidthPx = 920,
            columnGapPx = 0
        )

        assertEquals(1, layout.rows.size)
        assertEquals(4, layout.rows.first().segments.size)
        assertEquals(listOf(220, 230, 220, 190), layout.columnWidthsPx)
    }

    @Test
    fun `falls back to single full width column when space cannot fit two segments`() {
        val segments = listOf(
            "/android.widget.FrameLayout[0]",
            "/android.widget.LinearLayout[0]"
        )
        val layout = layoutRouteGrid(
            segments = segments,
            widthsPx = listOf(240, 250),
            maxWidthPx = 420,
            columnGapPx = 0
        )

        assertEquals(2, layout.rows.size)
        assertTrue(layout.rows.all(RouteRow::isFullWidth))
        assertEquals(250, layout.contentWidthPx)
    }
}
