package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Real strokes recorded on the Galaxy S26 Ultra with the S Pen (2026-12-16), each held still at the
 * end to snap: big "C" arcs that go ~300° round and tall upside-down "U" arcs, with the small hooks a
 * pen leaves when it lands and stops. All were meant as arcs.
 */
class DeviceStrokeTest {
    private fun strokes(name: String): List<List<Pt>> =
        requireNotNull(javaClass.getResource("/snap/$name")) { "missing fixture $name" }
            .readText()
            .lines()
            .filter { it.startsWith("result=") }
            .map { line ->
                line.substringAfter(" n=").substringAfter(" ").split(";").filter { "," in it }.map {
                    val (x, y) = it.split(",")
                    Pt(x.toFloat(), y.toFloat())
                }
            }

    @Test
    fun `S26 Ultra arcs snap to arcs`() {
        val results = strokes("s26-arcs.txt").map { ShapeRecognizer.recognize(it)?.label ?: "none" }
        assertEquals(List(9) { "Arc" }, results)
    }
}
