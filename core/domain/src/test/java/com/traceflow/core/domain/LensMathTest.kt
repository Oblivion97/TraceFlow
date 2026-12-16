package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LensMathTest {
    @Test
    fun `settles on the nearest item and never off the ends`() {
        assertEquals(0, LensMath.nearest(10f, 100f, 5))
        assertEquals(1, LensMath.nearest(60f, 100f, 5))
        assertEquals(4, LensMath.nearest(9999f, 100f, 5))
        assertEquals(0, LensMath.nearest(-50f, 100f, 5))
        assertEquals(0, LensMath.nearest(50f, 100f, 0))
    }

    @Test
    fun `faster drags stretch more, within limits`() {
        assertEquals(1f, LensMath.stretchFor(0f), 0f)
        assertTrue(LensMath.stretchFor(5f) > 1f)
        assertTrue(LensMath.stretchFor(10f) > LensMath.stretchFor(5f))
        assertEquals(LensMath.stretchFor(100f), LensMath.stretchFor(-100f), 0f)
        assertEquals(1.4f, LensMath.stretchFor(100f), 1e-4f)
    }
}
