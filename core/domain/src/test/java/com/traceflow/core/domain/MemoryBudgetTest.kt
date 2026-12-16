package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryBudgetTest {
    private val mb = 1024L * 1024

    @Test
    fun `filling every allowed layer stays inside the heap`() {
        for (heap in listOf(192L, 256L, 384L, 512L, 768L, 1024L, 2048L).map { it * mb }) {
            val budget = MemoryBudget(heap)
            for ((w, h) in listOf(1024 to 1024, 2048 to 2048, 2560 to 1600, 1440 to 3120, 4096 to 4096)) {
                if (budget.maxLayers(w, h) == 0) continue
                val used = budget.worstCaseBytes(w, h) + MemoryBudget.FIXED_OVERHEAD_BYTES
                assertTrue("heap ${heap / mb} MB, ${w}x$h uses ${used / mb} MB", used <= heap)
            }
        }
    }

    @Test
    fun `layer count is capped at 24`() {
        assertEquals(24, MemoryBudget(8L * 1024 * mb).maxLayers(1000, 1000))
    }

    @Test
    fun `bitmaps over the hardware draw limit are refused`() {
        val budget = MemoryBudget(16L * 1024 * mb)
        assertEquals(0, budget.maxLayers(6000, 6000))
        assertFalse(budget.fits(6000, 6000))
    }

    @Test
    fun `a typical phone heap allows a 2048 square with plenty of layers`() {
        val budget = MemoryBudget(512L * mb)
        assertTrue(budget.maxLayers(2048, 2048) >= 12)
        assertTrue(budget.fits(2560, 2560))
    }

    @Test
    fun `small heaps shrink the largest canvas`() {
        assertTrue(MemoryBudget(256L * mb).maxSquareSide() < MemoryBudget(512L * mb).maxSquareSide())
        assertTrue(MemoryBudget(256L * mb).fits(1024, 1024))
    }

    @Test
    fun `largest fitting keeps the shape and fits`() {
        val budget = MemoryBudget(256L * mb)
        val (w, h) = budget.largestFitting(4000, 2000)
        assertTrue(budget.fits(w, h))
        assertEquals(2.0, w.toDouble() / h, 0.01)
        assertFalse(budget.fits(w + 20, h + 10))
    }

    @Test
    fun `largest fitting leaves canvases that already fit alone`() {
        val budget = MemoryBudget(512L * mb)
        assertEquals(1600 to 2400, budget.largestFitting(1600, 2400))
    }

    @Test
    fun `no heap means nothing fits`() {
        val budget = MemoryBudget(32L * mb)
        assertEquals(0, budget.maxLayers(100, 100))
        assertFalse(budget.fits(100, 100))
    }
}
