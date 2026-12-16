package com.traceflow.core.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowLatencyPolicyTest {
    private fun ok(
        enabled: Boolean = true,
        ready: Boolean = true,
        eraser: Boolean = false,
        top: Boolean = true,
        gray: Boolean = false,
    ) = LowLatencyPolicy.eligible(enabled, ready, eraser, top, gray)

    @Test
    fun `a plain stroke on the top layer uses the overlay`() = assertTrue(ok())

    @Test
    fun `everything that needs the layers around it falls back`() {
        assertFalse("setting off", ok(enabled = false))
        assertFalse("overlay unavailable", ok(ready = false))
        assertFalse("eraser shows what is underneath", ok(eraser = true))
        assertFalse("a visible layer above would cover the stroke", ok(top = false))
        assertFalse("grayscale layers change the stroke colour", ok(gray = true))
    }
}
