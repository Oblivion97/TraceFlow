package com.traceflow.core.domain

import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.PalmRejection
import com.traceflow.core.domain.model.SideButtonAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PenRulesTest {
    @Test
    fun `pen draws unless the button is held`() {
        for (a in SideButtonAction.entries) assertEquals(PenIntent.DRAW, PenRules.intentFor(false, false, a))
    }

    @Test
    fun `side button runs the chosen action`() {
        assertEquals(PenIntent.ERASE, PenRules.intentFor(false, true, SideButtonAction.ERASER))
        assertEquals(PenIntent.SAMPLE, PenRules.intentFor(false, true, SideButtonAction.EYEDROPPER))
        assertEquals(PenIntent.UNDO, PenRules.intentFor(false, true, SideButtonAction.UNDO))
    }

    @Test
    fun `eraser end always erases`() {
        for (a in SideButtonAction.entries) {
            assertEquals(PenIntent.ERASE, PenRules.intentFor(true, false, a))
            assertEquals(PenIntent.ERASE, PenRules.intentFor(true, true, a))
        }
    }

    @Test
    fun `palm rejection off never ignores fingers`() {
        assertFalse(PenRules.ignoreFinger(PalmRejection.OFF, penDrawing = true, msSincePenNear = 0))
    }

    @Test
    fun `normal ignores fingers only while the pen draws`() {
        assertTrue(PenRules.ignoreFinger(PalmRejection.NORMAL, penDrawing = true, msSincePenNear = 0))
        assertFalse(PenRules.ignoreFinger(PalmRejection.NORMAL, penDrawing = false, msSincePenNear = 0))
    }

    @Test
    fun `strict also ignores fingers while the pen hovers or just left`() {
        assertTrue(PenRules.ignoreFinger(PalmRejection.STRICT, penDrawing = false, msSincePenNear = 0))
        assertTrue(PenRules.ignoreFinger(PalmRejection.STRICT, penDrawing = false, msSincePenNear = 599))
        assertFalse(PenRules.ignoreFinger(PalmRejection.STRICT, penDrawing = false, msSincePenNear = 600))
        assertFalse(PenRules.ignoreFinger(PalmRejection.STRICT, penDrawing = false, msSincePenNear = null))
    }

    @Test
    fun `dragged rail snaps to the nearer edge and keeps its height`() {
        assertEquals(DockSide.LEFT to 0.4f, DockMath.snap(0.2f, 0.4f))
        assertEquals(DockSide.RIGHT to 0.7f, DockMath.snap(0.8f, 0.7f))
        assertEquals(DockSide.RIGHT to DockMath.MAX_OFFSET, DockMath.snap(0.5f, 1.2f))
        assertEquals(DockSide.LEFT to DockMath.MIN_OFFSET, DockMath.snap(0f, -1f))
    }
}
