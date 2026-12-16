package com.traceflow.core.domain

import com.traceflow.core.domain.model.LayerTransform
import org.junit.Assert.assertEquals
import org.junit.Test

class LayerTransformTest {
    private val eps = 0.01f

    private fun assertPoint(
        expected: Pair<Float, Float>,
        actual: Pair<Float, Float>,
    ) {
        assertEquals("x", expected.first, actual.first, eps)
        assertEquals("y", expected.second, actual.second, eps)
    }

    @Test
    fun `fit centre fits the long side and centres the image`() {
        val t = LayerTransform.fitCenter(400, 200, 200, 200)
        assertEquals(0.5f, t.scale, 0f)
        assertPoint(0f to 50f, t.map(400, 200, 0f, 0f))
        assertPoint(200f to 150f, t.map(400, 200, 400f, 200f))
    }

    @Test
    fun `identity maps every pixel to itself`() {
        val t = LayerTransform.identity(300, 100)
        assertPoint(0f to 0f, t.map(300, 100, 0f, 0f))
        assertPoint(123f to 45f, t.map(300, 100, 123f, 45f))
    }

    @Test
    fun `the image centre always maps to the transform centre`() {
        val t = LayerTransform(70f, 30f, 2.5f, rotation = 33f, flipH = true, flipV = true)
        assertPoint(70f to 30f, t.map(80, 40, 40f, 20f))
    }

    @Test
    fun `translate moves every point by the same amount`() {
        val t = LayerTransform.identity(100, 100).translated(15f, -5f)
        assertPoint(15f to -5f, t.map(100, 100, 0f, 0f))
    }

    @Test
    fun `scaling about a point keeps that point fixed`() {
        val t = LayerTransform.identity(100, 100)
        val pivotImage = 20f to 80f
        val before = t.map(100, 100, pivotImage.first, pivotImage.second)
        val scaled = t.scaledAbout(3f, before.first, before.second)
        assertPoint(before, scaled.map(100, 100, pivotImage.first, pivotImage.second))
        assertEquals(3f, scaled.scale, 0f)
    }

    @Test
    fun `scale is clamped`() {
        val t = LayerTransform.identity(10, 10)
        assertEquals(LayerTransform.MAX_SCALE, t.scaledAbout(1e6f, 0f, 0f).scale, 0f)
        assertEquals(LayerTransform.MIN_SCALE, t.scaledAbout(1e-6f, 0f, 0f).scale, 0f)
    }

    @Test
    fun `rotating about a point keeps that point fixed and turns clockwise on screen`() {
        val t = LayerTransform.identity(100, 100)
        val r = t.rotatedAbout(90f, 0f, 0f)
        assertPoint(0f to 0f, r.map(100, 100, 0f, 0f))
        // Screen y points down, so +90 degrees takes (100, 0) to (0, 100).
        assertPoint(0f to 100f, r.map(100, 100, 100f, 0f))
    }

    @Test
    fun `horizontal flip mirrors left and right in place`() {
        val t = LayerTransform.identity(100, 50)
        val f = t.flippedHorizontally()
        assertPoint(100f to 0f, f.map(100, 50, 0f, 0f))
        assertPoint(0f to 50f, f.map(100, 50, 100f, 50f))
    }

    @Test
    fun `vertical flip mirrors top and bottom in place`() {
        val f = LayerTransform.identity(100, 50).flippedVertically()
        assertPoint(0f to 50f, f.map(100, 50, 0f, 0f))
    }

    @Test
    fun `flipping a rotated image mirrors it across the screen axis`() {
        val t = LayerTransform.identity(100, 100).rotatedAbout(30f, 50f, 50f)
        val f = t.flippedHorizontally()
        // A screen-horizontal mirror around x = 50 maps x -> 100 - x and keeps y.
        for ((u, v) in listOf(0f to 0f, 100f to 0f, 30f to 70f)) {
            val (x, y) = t.map(100, 100, u, v)
            assertPoint((100f - x) to y, f.map(100, 100, u, v))
        }
    }

    @Test
    fun `flipping twice is a no-op`() {
        val t = LayerTransform(10f, 20f, 1.5f, rotation = 40f)
        assertEquals(t, t.flippedHorizontally().flippedHorizontally())
        assertEquals(t, t.flippedVertically().flippedVertically())
    }

    @Test
    fun `rotation is normalised to -180 to 180`() {
        assertEquals(-90f, LayerTransform.normalize(270f), 0f)
        assertEquals(180f, LayerTransform.normalize(-180f), 0f)
        assertEquals(10f, LayerTransform.normalize(730f), 0f)
    }

    @Test
    fun `corners follow the image order`() {
        val c = LayerTransform.identity(10, 20).corners(10, 20)
        assertEquals(listOf(0f to 0f, 10f to 0f, 10f to 20f, 0f to 20f), c)
    }
}
