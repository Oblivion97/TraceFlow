package com.traceflow.core.domain

import com.traceflow.core.domain.PuckMath.Axis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PuckMathTest {
    @Test
    fun `size fraction round-trips`() {
        listOf(1f, 2f, 12f, 50f, 200f, 400f).forEach { size ->
            assertEquals(size, PuckMath.fractionToSize(PuckMath.sizeToFraction(size)), 0.01f)
        }
    }

    @Test
    fun `size curve gives small sizes most of the travel`() {
        // Half the travel should land well below half the max size.
        assertTrue(PuckMath.fractionToSize(0.5f) < PuckMath.MAX_SIZE / 3f)
    }

    @Test
    fun `size and fraction are clamped`() {
        assertEquals(PuckMath.MIN_SIZE, PuckMath.fractionToSize(-1f), 0f)
        assertEquals(PuckMath.MAX_SIZE, PuckMath.fractionToSize(2f), 0f)
        assertEquals(0f, PuckMath.sizeToFraction(-10f), 0f)
        assertEquals(1f, PuckMath.sizeToFraction(9999f), 0f)
    }

    @Test
    fun `dragging up grows the brush and down shrinks it`() {
        val start = 12f
        assertTrue(PuckMath.dragSize(start, dy = -50f, travel = 300f) > start)
        assertTrue(PuckMath.dragSize(start, dy = 50f, travel = 300f) < start)
        assertEquals(PuckMath.MAX_SIZE, PuckMath.dragSize(start, dy = -10_000f, travel = 300f), 0f)
        assertEquals(PuckMath.MIN_SIZE, PuckMath.dragSize(start, dy = 10_000f, travel = 300f), 0f)
    }

    @Test
    fun `opacity drag never reaches zero`() {
        assertEquals(PuckMath.MIN_OPACITY, PuckMath.dragOpacity(0.5f, dx = -10_000f, travel = 300f), 0f)
        assertEquals(1f, PuckMath.dragOpacity(0.5f, dx = 10_000f, travel = 300f), 0f)
        assertEquals(0.75f, PuckMath.dragOpacity(0.5f, dx = 75f, travel = 300f), 0.0001f)
    }

    @Test
    fun `zero travel leaves values unchanged`() {
        assertEquals(12f, PuckMath.dragSize(12f, -50f, 0f), 0f)
        assertEquals(0.4f, PuckMath.dragOpacity(0.4f, 50f, 0f), 0f)
        assertEquals(0.4f, PuckMath.dragUnit(0.4f, 50f, 0f), 0f)
    }

    @Test
    fun `axis locks to the dominant direction after slop`() {
        assertEquals(Axis.NONE, PuckMath.lockAxis(3f, -4f, slop = 8f))
        assertEquals(Axis.VERTICAL, PuckMath.lockAxis(5f, -20f, slop = 8f))
        assertEquals(Axis.HORIZONTAL, PuckMath.lockAxis(-20f, 5f, slop = 8f))
    }

    @Test
    fun `unit drag is clamped to 0 to 1`() {
        assertEquals(1f, PuckMath.dragUnit(0.9f, 100f, 100f), 0f)
        assertEquals(0f, PuckMath.dragUnit(0.1f, -100f, 100f), 0f)
        assertEquals(0.6f, PuckMath.dragUnit(0.5f, 10f, 100f), 0.0001f)
    }
}
