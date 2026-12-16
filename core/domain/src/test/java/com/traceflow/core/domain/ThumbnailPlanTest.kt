package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailPlanTest {
    @Test
    fun `missing and changed layers are stale, unchanged ones are not`() {
        val current = listOf("a" to 1L, "b" to 4L, "c" to 0L)
        val cached = mapOf("a" to 1L, "b" to 3L)
        assertEquals(listOf("b", "c"), ThumbnailPlan.stale(current, cached))
    }

    @Test
    fun `nothing is stale when every version matches`() {
        val current = listOf("a" to 2L)
        assertEquals(emptyList<String>(), ThumbnailPlan.stale(current, mapOf("a" to 2L)))
    }

    @Test
    fun `deleted layers are reported for cleanup`() {
        val current = listOf("a" to 1L)
        assertEquals(setOf("x", "y"), ThumbnailPlan.removed(current, mapOf("a" to 1L, "x" to 1L, "y" to 9L)))
    }
}
