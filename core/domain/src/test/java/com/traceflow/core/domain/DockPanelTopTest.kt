package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Side panels (tool rail, layer strip) never slide over the top bar or the bottom controls. */
class DockPanelTopTest {
    private fun top(centre: Float) =
        DockMath.panelTop(centre, panelHeight = 200f, areaHeight = 1000f, topReserve = 80f, bottomReserve = 100f)

    @Test
    fun `a panel in the middle stays where it was dropped`() = assertEquals(400f, top(500f), 0f)

    @Test
    fun `dragged to the very top it stops below the top bar`() = assertEquals(80f, top(0f), 0f)

    @Test
    fun `dragged to the very bottom it stops above the bottom controls`() {
        // Bottom edge sits exactly at 1000 - 100.
        assertEquals(700f, top(1000f), 0f)
    }

    @Test
    fun `a panel taller than the gap is centred in it`() {
        val t = DockMath.panelTop(0f, panelHeight = 900f, areaHeight = 1000f, topReserve = 80f, bottomReserve = 100f)
        // Gap is 80..900 (820 high); the 900 panel overhangs it by 40 at each end.
        assertEquals(40f, t, 0f)
    }
}

/** Both side panels may share an edge when there is room; they never overlap. */
class DockPanelBesideTest {
    // Area 1000 high, usable band 80..900; the other panel occupies 300..500; gap 10.
    private fun beside(
        centre: Float,
        height: Float = 200f,
    ) = DockMath.panelTopBeside(
        centre,
        height,
        otherTop = 300f,
        otherHeight = 200f,
        area = DockArea(height = 1000f, topReserve = 80f, bottomReserve = 100f, gap = 10f),
    )

    @Test
    fun `dropped clear of the other panel it stays where it was dropped`() = assertEquals(600f, beside(700f))

    @Test
    fun `dropped on top of the other panel it moves to the nearer free side`() {
        assertEquals(510f, beside(480f)) // nearer below
        assertEquals(90f, beside(320f)) // nearer above
    }

    @Test
    fun `when only one side has room it goes there`() {
        // 250 tall: above would need top 40, under the top bar; below fits at 510.
        assertEquals(510f, beside(350f, height = 250f))
    }

    @Test
    fun `no room for both on one edge gives null`() = assertNull(beside(400f, height = 500f))
}
