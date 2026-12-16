package com.traceflow.core.domain

import com.traceflow.core.domain.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StabilizerTest {
    @Test
    fun strengthZeroPassesPointsThrough() {
        val s = Stabilizer(0)
        s.add(StrokePoint(0f, 0f, 0.5f))
        val p = s.add(StrokePoint(10f, 20f, 1f))
        assertEquals(10f, p.x, 0.0001f)
        assertEquals(20f, p.y, 0.0001f)
        assertEquals(1f, p.pressure, 0.0001f)
    }

    @Test
    fun higherStrengthTrailsFurtherBehind() {
        val weak = Stabilizer(2).apply { add(StrokePoint(0f, 0f, 1f)) }.add(StrokePoint(100f, 0f, 1f))
        val strong = Stabilizer(9).apply { add(StrokePoint(0f, 0f, 1f)) }.add(StrokePoint(100f, 0f, 1f))
        assertTrue(strong.x < weak.x)
        assertTrue(weak.x < 100f)
    }

    @Test
    fun strengthIsClamped() {
        assertEquals(Stabilizer(10).follow, Stabilizer(99).follow, 0f)
        assertEquals(1f, Stabilizer(-5).follow, 0f)
    }

    @Test
    fun finishCatchesUpToPenLift() {
        val s = Stabilizer(8)
        s.add(StrokePoint(0f, 0f, 1f))
        s.add(StrokePoint(100f, 100f, 1f))
        val tail = s.finish(StrokePoint(100f, 100f, 0.2f))
        assertTrue(tail.isNotEmpty())
        val last = tail.last()
        assertEquals(100f, last.x, 0.0001f)
        assertEquals(100f, last.y, 0.0001f)
        assertEquals(0.2f, last.pressure, 0.0001f)
    }

    @Test
    fun finishWithNothingPendingIsEmpty() {
        assertTrue(Stabilizer(5).finish(StrokePoint(1f, 1f, 1f)).isEmpty())
    }
}
