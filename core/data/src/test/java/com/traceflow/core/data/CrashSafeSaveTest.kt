package com.traceflow.core.data

import android.graphics.Color
import com.traceflow.core.engine.Editor
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.stroke
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.EmptyCoroutineContext

/** P1-07: killing the app mid-save must never lose the last saved version. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CrashSafeSaveTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var store: ProjectStore

    @Before
    fun setUp() {
        // Copies run inline: Robolectric's main thread is busy running the test itself.
        store = ProjectStore(tmp.newFolder("projects"), EmptyCoroutineContext)
    }

    /** Behaves like a disk that dies (or a process that is killed) after [limit] bytes. */
    private class FailingStream(out: OutputStream, private val limit: Int) : FilterOutputStream(out) {
        private var written = 0

        override fun write(b: Int) {
            if (++written > limit) throw IOException("simulated crash")
            out.write(b)
        }

        override fun write(
            b: ByteArray,
            off: Int,
            len: Int,
        ) {
            for (i in off until off + len) write(b[i].toInt())
        }
    }

    private fun editor(): Editor =
        Editor(64, 48, "Safe").apply {
            addRasterLayer()
            stroke(this, 4f, 4f, 60f, 44f)
        }

    private fun File.sibling(suffix: String) = File(parentFile, name + suffix)

    @Test
    fun `a save that dies half way keeps the previous version`() =
        runTest {
            val ed = editor()
            val file = store.newFile("Safe")
            store.save(file, store.snapshot(ed))
            val v1Pixels = pixels(ed.layers.single().bitmap)
            val v1Props = ed.layers.map { it.props }

            stroke(ed, 4f, 44f, 60f, 4f, color = Color.RED)
            ed.addRasterLayer()
            for (limit in listOf(0, 10, 200, 2_000)) {
                try {
                    store.save(file, store.snapshot(ed)) { FailingStream(FileOutputStream(it), limit) }
                    fail("save should have failed at $limit bytes")
                } catch (expected: IOException) {
                    // expected
                }
                val loaded = store.load(file)
                assertEquals(v1Props, loaded.layers.map { it.props })
                assertArrayEquals(v1Pixels, pixels(loaded.layers.single().bitmap))
                assertFalse("partial temp file must be removed", file.sibling(".tmp").exists())
                assertFalse(file.sibling(".bak").exists())
            }
        }

    @Test
    fun `a successful save replaces the file and leaves no leftovers`() =
        runTest {
            val ed = editor()
            val file = store.newFile("Safe")
            store.save(file, store.snapshot(ed))
            ed.addRasterLayer()
            store.save(file, store.snapshot(ed))
            assertEquals(2, store.load(file).layers.size)
            assertEquals(listOf(file.name), store.dir.list()?.toList())
        }

    @Test
    fun `recovery deletes a stale temp file when the project exists`() =
        runTest {
            val file = store.newFile("A")
            store.save(file, store.snapshot(editor()))
            file.sibling(".tmp").writeText("half written")
            file.sibling(".bak").writeText("old")
            assertTrue(store.recover().isEmpty())
            assertEquals(listOf(file.name), store.dir.list()?.toList())
            assertTrue(store.isCompleteProject(file))
        }

    @Test
    fun `recovery promotes a complete temp file when the crash hit after the old file moved aside`() =
        runTest {
            val file = store.newFile("B")
            store.save(file, store.snapshot(editor()))
            // Simulate: new version fully written to .tmp, old version renamed to .bak, then killed.
            val newer = editor().apply { addRasterLayer() }
            val scratch = store.newFile("scratch")
            store.save(scratch, store.snapshot(newer))
            file.renameTo(file.sibling(".bak"))
            scratch.renameTo(file.sibling(".tmp"))

            assertEquals(listOf("B"), store.recover())
            assertEquals(2, store.load(file).layers.size)
            assertEquals(listOf(file.name), store.dir.list()?.toList())
        }

    @Test
    fun `recovery restores the backup when the temp file is incomplete`() =
        runTest {
            val file = store.newFile("C")
            store.save(file, store.snapshot(editor()))
            file.renameTo(file.sibling(".bak"))
            file.sibling(".tmp").writeBytes(byteArrayOf(0x50, 0x4b, 0x03))

            assertEquals(listOf("C"), store.recover())
            assertEquals(1, store.load(file).layers.size)
            assertEquals(listOf(file.name), store.dir.list()?.toList())
        }

    @Test
    fun `recovery drops an incomplete temp file of a never-saved project`() =
        runTest {
            val file = store.newFile("D")
            file.sibling(".tmp").writeText("garbage")
            assertTrue(store.recover().isEmpty())
            assertTrue(store.dir.list()?.isEmpty() == true)
        }

    @Test
    fun `new file names skip names with leftovers`() {
        val file = store.newFile("E")
        file.sibling(".bak").writeText("x")
        assertEquals("E 2.tflow", store.newFile("E").name)
    }
}
