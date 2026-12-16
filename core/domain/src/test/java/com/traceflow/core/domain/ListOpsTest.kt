package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListOpsTest {
    @Test
    fun movedUpAndDown() {
        val l = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), l.moved(0, 2))
        assertEquals(listOf("d", "a", "b", "c"), l.moved(3, 0))
        assertEquals(l, l.moved(1, 1))
    }

    @Test
    fun movedClampsTarget() {
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").moved(0, 99))
    }

    @Test
    fun insertedAndRemoved() {
        assertEquals(listOf("a", "x", "b"), listOf("a", "b").inserted(1, "x"))
        assertEquals(listOf("a", "b", "x"), listOf("a", "b").inserted(99, "x"))
        assertEquals(listOf("b"), listOf("a", "b").removedAt(0))
    }

    @Test
    fun pressureCurveBounds() {
        assertEquals(10f, PressureCurve.width(10f, 1f), 0.0001f)
        assertEquals(1.5f, PressureCurve.width(10f, 0f, minRatio = 0.15f), 0.0001f)
        assertEquals(10f, PressureCurve.width(10f, 5f), 0.0001f)
        assertTrue(PressureCurve.width(0.1f, 0f) >= 0.5f)
    }

    @Test
    fun pressureCurveGammaSoftensStart() {
        val soft = PressureCurve.width(10f, 0.5f, gamma = 2f)
        val linear = PressureCurve.width(10f, 0.5f, gamma = 1f)
        assertTrue(soft < linear)
    }
}
