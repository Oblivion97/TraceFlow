package com.traceflow.core.data

import android.graphics.Color
import com.traceflow.core.domain.model.LayerType
import com.traceflow.core.engine.Editor
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isRedish
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import com.traceflow.core.engine.TestPixels.stroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.EmptyCoroutineContext

/** QA (tester) edge cases for P1-01 (save/load), P1-02 and P1-07. See docs/qa/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaPhase1DataTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var store: ProjectStore

    @Before
    fun setUp() {
        store = ProjectStore(tmp.newFolder("projects"), EmptyCoroutineContext)
    }

    private fun File.sibling(suffix: String) = File(parentFile, name + suffix)

    private fun traced(): Editor =
        Editor(160, 90, "QA").apply {
            requireNotNull(addReferenceLayer(solid(320, 180, Color.RED)))
            stroke(this, 10f, 45f, 150f, 45f)
        }

    // ------------------------------------------------------------ P1-01 / reference workflow

    @Test
    fun `P1-01 a reopened trace still keeps the photo out of export`() =
        runBlocking {
            val file = store.newFile("QA")
            store.save(file, store.snapshot(traced()))
            val loaded = store.load(file)
            val ref = loaded.layers.first().props
            assertEquals(LayerType.REFERENCE, ref.type)
            assertTrue(ref.locked && ref.excludeFromExport)
            assertEquals(0.35f, ref.opacity, 0f)
            assertEquals(loaded.layers.last().props.id, loaded.activeLayerId)
            assertEquals(0, countMatching(loaded.flatten()) { isRedish(it) })
            loaded.setActive(ref.id)
            assertEquals("Layer is locked", stroke(loaded, 5f, 5f, 50f, 50f))
        }

    @Test
    fun `P1-01 tiny and non-square canvases round-trip pixels exactly`() =
        runBlocking {
            for ((w, h) in listOf(1 to 1, 3 to 701, 513 to 2)) {
                val ed = Editor(w, h, "QA").apply { addRasterLayer() }
                ed.layers.single().bitmap.eraseColor(Color.argb(128, 10, 200, 30))
                val file = store.newFile("QA")
                store.save(file, store.snapshot(ed))
                val loaded = store.load(file)
                assertEquals(w, loaded.width)
                assertEquals(h, loaded.height)
                assertArrayEquals(pixels(ed.layers.single().bitmap), pixels(loaded.layers.single().bitmap))
            }
        }

    @Test
    fun `P1-03 retest after undoing paint on a reference the original is saved again`() =
        runBlocking {
            val ed = traced()
            val ref = ed.layers.first()
            ed.updateProps(ref.props.id, recordUndo = true) { it.copy(locked = false) }
            ed.setActive(ref.props.id)
            stroke(ed, 5f, 5f, 150f, 80f)
            ed.undo()
            val file = store.newFile("Undo")
            store.save(file, store.snapshot(ed))
            val loaded = store.load(file).layers.first()
            assertNotNull("refs/ original missing after save", loaded.source)
            assertEquals(ref.props.transform, loaded.props.transform)
        }

    // ------------------------------------------------------------ P1-02

    @Test
    fun `P1-02 ProjectManifest imports nothing from android`() {
        val src = File("src/main/java/com/traceflow/core/data/ProjectManifest.kt")
        assertTrue("run from the module directory: ${src.absolutePath}", src.exists())
        val androidImports = src.readLines().filter { it.trim().startsWith("import android") }
        assertTrue("android imports: $androidImports", androidImports.isEmpty())
    }

    // ------------------------------------------------------------ P1-07

    @Test
    fun `P1-07 a file from a newer TraceFlow is refused and left untouched`() =
        runBlocking {
            val file = File(store.dir, "Future.tflow")
            ZipOutputStream(FileOutputStream(file)).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write("""{"formatVersion":99,"name":"F","width":10,"height":10,"layers":[]}""".toByteArray())
                zip.closeEntry()
            }
            val bytes = file.readBytes()
            try {
                store.load(file)
                fail("newer format must not load")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("newer"))
            }
            assertTrue(store.recover().isEmpty())
            assertArrayEquals(bytes, file.readBytes())
        }

    @Test
    fun `P1-07 a corrupt project file throws instead of opening blank, and recovery leaves it alone`() =
        runBlocking {
            val file = File(store.dir, "Broken.tflow")
            file.writeBytes(ByteArray(300) { (it * 7).toByte() })
            try {
                store.load(file)
                fail("garbage must not load")
            } catch (expected: Exception) {
                // reported to the user by the view model
            }
            assertFalse(store.isCompleteProject(file))
            assertTrue(store.recover().isEmpty())
            assertTrue(file.exists())
        }

    @Test
    fun `P1-07 a failed first save leaves nothing behind and the next save works`() =
        runBlocking {
            val ed = traced()
            val file = store.newFile("First")
            try {
                store.save(file, store.snapshot(ed)) { FailAfter(FileOutputStream(it), 500) }
                fail("save should fail")
            } catch (expected: IOException) {
                // expected
            }
            assertFalse(file.exists())
            assertTrue(store.dir.list()?.isEmpty() == true)
            store.save(file, store.snapshot(ed))
            assertEquals(listOf(file.name), store.dir.list()?.toList())
            assertEquals(ed.layers.map { it.props }, store.load(file).layers.map { it.props })
        }

    @Test
    fun `P1-07 a save that dies keeps the previous transformed reference and its original`() =
        runBlocking {
            val ed = traced()
            val ref = ed.layers.first()
            ed.beginTransform(ref.props.id)
            ed.setTransform(requireNotNull(ref.props.transform).rotatedAbout(30f, 80f, 45f))
            ed.commitTransform()
            val file = store.newFile("Ref")
            store.save(file, store.snapshot(ed))
            val savedProps = ed.layers.map { it.props }
            ed.addRasterLayer()
            val probe = store.newFile("Probe")
            store.save(probe, store.snapshot(ed))
            val fullSize = probe.length().toInt()
            probe.delete()
            // Including a crash on the very last byte of the new file.
            for (limit in listOf(0, 100, fullSize / 2, fullSize - 1)) {
                try {
                    store.save(file, store.snapshot(ed)) { FailAfter(FileOutputStream(it), limit) }
                    fail("save should have failed at $limit of $fullSize bytes")
                } catch (expected: IOException) {
                    // expected
                }
                val loaded = store.load(file)
                assertEquals(savedProps, loaded.layers.map { it.props })
                assertNotNull("original lost at $limit bytes", loaded.layers.first().source)
            }
        }

    @Test
    fun `P1-07 recovery waits for a save that is still writing`() =
        runBlocking {
            val file = store.newFile("Slow")
            store.save(file, store.snapshot(traced()))
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val snap = store.snapshot(traced())
            val saving =
                async(Dispatchers.IO) {
                    store.save(file, snap) { Gate(FileOutputStream(it), started, release) }
                }
            assertTrue(started.await(10, TimeUnit.SECONDS))
            // While the temp file is being written, recovery must not run (it would delete the temp file).
            val early = withTimeoutOrNull(500) { store.recover() }
            assertNull("recover ran during a save", early)
            assertTrue(file.sibling(".tmp").exists())
            release.countDown()
            saving.await()
            assertTrue(store.recover().isEmpty())
            assertEquals(listOf(file.name), store.dir.list()?.toList())
            assertTrue(store.isCompleteProject(file))
        }

    /** A disk that dies after [limit] bytes. */
    private class FailAfter(out: OutputStream, private val limit: Int) : FilterOutputStream(out) {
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

    /** Signals [started] on the first write, then blocks until [release]. */
    private class Gate(
        out: OutputStream,
        private val started: CountDownLatch,
        private val release: CountDownLatch,
    ) : FilterOutputStream(out) {
        override fun write(b: Int) {
            started.countDown()
            release.await(10, TimeUnit.SECONDS)
            out.write(b)
        }

        override fun write(
            b: ByteArray,
            off: Int,
            len: Int,
        ) {
            started.countDown()
            release.await(10, TimeUnit.SECONDS)
            out.write(b, off, len)
        }
    }
}
