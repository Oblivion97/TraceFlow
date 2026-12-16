package com.traceflow.core.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.traceflow.core.engine.Editor
import com.traceflow.core.engine.TestPixels.pixels
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.coroutines.EmptyCoroutineContext

/** P1-03: a reference's transform and original image are saved, so it re-renders at full quality later. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransformPersistenceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun twoTone(
        w: Int,
        h: Int,
    ): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawRect(0f, 0f, w / 2f, h.toFloat(), Paint().apply { color = Color.RED })
        c.drawRect(w / 2f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.BLUE })
        return b
    }

    @Test
    fun `transform and original survive save and load`() =
        runTest {
            val store = ProjectStore(tmp.newFolder("p"), EmptyCoroutineContext)
            val ed = Editor(200, 100, "T")
            requireNotNull(ed.addReferenceLayer(twoTone(200, 100)))
            val ref = ed.layers.first()
            ed.beginTransform(ref.props.id)
            ed.setTransform(
                requireNotNull(ed.transformSession).current.rotatedAbout(30f, 100f, 50f).translated(12f, -7f),
            )
            ed.commitTransform()

            val file = store.newFile("T")
            store.save(file, store.snapshot(ed))
            val back = store.load(file).layers.first()

            assertEquals(ref.props, back.props)
            assertEquals(200, requireNotNull(back.source).width)
            assertArrayEquals(pixels(requireNotNull(ref.source)), pixels(requireNotNull(back.source)))
            assertArrayEquals(pixels(ref.bitmap), pixels(back.bitmap))
        }

    @Test
    fun `a reference saved without its original loads without a transform`() =
        runTest {
            val store = ProjectStore(tmp.newFolder("q"), EmptyCoroutineContext)
            val ed = Editor(50, 50, "T")
            requireNotNull(ed.addReferenceLayer(twoTone(50, 50)))
            // Simulate a file from before originals were kept: drop refs/ from the archive.
            val file = store.newFile("Old")
            store.save(file, store.snapshot(ed))
            val stripped = tmp.newFile("stripped.tflow")
            java.util.zip.ZipFile(file).use { zin ->
                java.util.zip.ZipOutputStream(stripped.outputStream()).use { zout ->
                    zin.entries().asSequence().filterNot { it.name.startsWith("refs/") }.forEach { e ->
                        zout.putNextEntry(java.util.zip.ZipEntry(e.name))
                        zin.getInputStream(e).use { it.copyTo(zout) }
                        zout.closeEntry()
                    }
                }
            }
            val back = store.load(stripped).layers.first()
            assertNull(back.source)
            assertNull(back.props.transform)
        }
}
