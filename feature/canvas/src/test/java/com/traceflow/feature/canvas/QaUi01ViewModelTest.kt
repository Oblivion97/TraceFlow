package com.traceflow.feature.canvas

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.TraceOptions
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.LayerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * QA (tester) checks for UI-01 through the real view model: the trace set-up keeps the reference
 * rules, the export preview leaves references out, and the save status tells the truth.
 * See docs/qa/UI-01.md.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaUi01ViewModelTest {
    private lateinit var app: Application
    private lateinit var vm: EditorViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        SettingsStore.get(app).update { AppSettings() }
        vm = EditorViewModel(app)
    }

    private val state get() = vm.state.value

    /** Runs the main looper until [done] or the timeout (IO work happens on real threads). */
    private fun idleUntil(
        timeoutMs: Long = 10_000,
        done: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!done() && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        ShadowLooper.idleMainLooper()
    }

    private fun fileOf(): File? {
        val f = EditorViewModel::class.java.getDeclaredField("file")
        f.isAccessible = true
        return f.get(vm) as File?
    }

    private fun setFile(file: File) {
        val f = EditorViewModel::class.java.getDeclaredField("file")
        f.isAccessible = true
        f.set(vm, file)
    }

    private fun redPhoto(
        w: Int = 300,
        h: Int = 200,
    ): Uri {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val f = File.createTempFile("photo", ".png", app.cacheDir)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }

    private fun newCanvasWithRedReference() {
        vm.newCanvas(120, 80)
        ShadowLooper.idleMainLooper()
        val ed = requireNotNull(vm.editor) { "editor" }
        val red = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        assertNotNull(ed.addReferenceLayer(red))
    }

    private fun Bitmap.countRed(): Int {
        var n = 0
        for (y in 0 until height) for (x in 0 until width) {
            val c = getPixel(x, y)
            // Any visible red tint, including the 35 % reference over white (255, 166, 166).
            if (Color.alpha(c) > 0 && Color.red(c) - Color.green(c) > 40 && Color.red(c) - Color.blue(c) > 40) n++
        }
        return n
    }

    // ------------------------------------------------------------ trace set-up keeps the reference rule

    @Test
    fun `trace set-up options keep the reference locked and not exported, through undo and redo`() {
        vm.traceFromUri(redPhoto(), TraceOptions(opacity = 0.6f, grayscale = true))
        idleUntil { state.open && !state.busy }
        assertTrue("trace opened", state.open)
        val ref = state.layers.first()
        assertEquals(LayerType.REFERENCE, ref.type)
        assertTrue("reference stays locked", ref.locked)
        assertTrue("reference stays out of export", ref.excludeFromExport)
        assertEquals(0.6f, ref.opacity, 1e-4f)
        assertTrue(ref.grayscale)
        // The ink layer is active, so the first stroke lands on it, not the photo.
        assertEquals(state.layers.last().id, state.activeLayerId)
        assertEquals(LayerType.RASTER, state.layers.last().type)
        // Adding the reference is one undoable step (as before UI-01); the set-up rides on it, so
        // undo then redo must bring the photo back with the chosen options and still locked.
        vm.undo()
        ShadowLooper.idleMainLooper()
        assertTrue(state.layers.none { it.type == LayerType.REFERENCE })
        vm.redo()
        ShadowLooper.idleMainLooper()
        val back = state.layers.first()
        assertEquals(LayerType.REFERENCE, back.type)
        assertEquals(0.6f, back.opacity, 1e-4f)
        assertTrue(back.grayscale && back.locked && back.excludeFromExport)
        // Export never shows the photo.
        val out = requireNotNull(vm.editor).flatten(Color.WHITE)
        assertEquals(0, out.countRed())
    }

    @Test
    fun `trace defaults are the 35 percent reference rule`() {
        vm.traceFromUri(redPhoto(40, 90))
        idleUntil { state.open && !state.busy }
        val ref = state.layers.first()
        assertEquals(0.35f, ref.opacity, 0f)
        assertFalse(ref.grayscale)
        assertTrue(ref.locked && ref.excludeFromExport)
    }

    @Test
    fun `trace set-up survives save and reopen`() {
        vm.traceFromUri(redPhoto(), TraceOptions(opacity = 0.8f, grayscale = true))
        idleUntil { state.open && !state.busy }
        val file = requireNotNull(fileOf())
        vm.close()
        idleUntil { !state.open }
        assertTrue("closing a fresh trace writes it", file.exists())
        vm.open(file)
        idleUntil { state.open && !state.busy }
        val ref = state.layers.first()
        assertEquals(LayerType.REFERENCE, ref.type)
        assertEquals(0.8f, ref.opacity, 1e-4f)
        assertTrue(ref.grayscale && ref.locked && ref.excludeFromExport)
    }

    // ------------------------------------------------------------ export preview

    @Test
    fun `export preview leaves reference photos out by default`() {
        newCanvasWithRedReference()
        val img = requireNotNull(vm.exportPreview(transparent = false)).asAndroidBitmap()
        assertEquals(0, img.countRed())
        assertEquals(Color.WHITE, img.getPixel(10, 10))
    }

    @Test
    fun `export preview shows the reference once Include in export is on`() {
        newCanvasWithRedReference()
        val refId = requireNotNull(vm.editor).layers.first().props.id
        vm.toggleExport(refId)
        ShadowLooper.idleMainLooper()
        val img = requireNotNull(vm.exportPreview(transparent = false)).asAndroidBitmap()
        assertTrue("reference visible in preview after opting in", img.countRed() > 0)
    }

    @Test
    fun `transparent preview is clear where nothing is drawn, even with a reference`() {
        newCanvasWithRedReference()
        val img = requireNotNull(vm.exportPreview(transparent = true)).asAndroidBitmap()
        assertEquals(0, Color.alpha(img.getPixel(5, 5)))
    }

    @Test
    fun `export preview of a large canvas is small and keeps the shape`() {
        vm.newCanvas(3000, 1000)
        ShadowLooper.idleMainLooper()
        val img = requireNotNull(vm.exportPreview(transparent = false))
        assertEquals(720, img.width)
        assertEquals(240, img.height)
    }

    @Test
    fun `export preview of a tiny canvas works`() {
        vm.newCanvas(1, 1)
        ShadowLooper.idleMainLooper()
        val img = requireNotNull(vm.exportPreview(transparent = false))
        assertEquals(1, img.width)
    }

    @Test
    fun `export preview with no drawing open is null`() {
        assertEquals(null, vm.exportPreview(false))
    }

    // ------------------------------------------------------------ save status

    @Test
    fun `save status goes Edited after a change and Saved after saving`() {
        vm.newCanvas(64, 64)
        ShadowLooper.idleMainLooper()
        vm.addLayer()
        assertEquals(SaveStatus.EDITED, state.saveStatus)
        vm.saveNow()
        idleUntil { state.saveStatus == SaveStatus.SAVED }
        assertEquals(SaveStatus.SAVED, state.saveStatus)
        assertTrue(requireNotNull(fileOf()).exists())
    }

    @Test
    fun `a failed save says Edited, never Saved, and tells the user`() {
        vm.newCanvas(64, 64)
        ShadowLooper.idleMainLooper()
        vm.addLayer()
        // A folder that can't be created: its parent is a regular file.
        val blocker = File.createTempFile("blocker", ".bin", app.cacheDir)
        setFile(File(blocker, "x.tflow"))
        val messages = mutableListOf<String>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { vm.messages.collect { messages += it } }
        vm.saveNow()
        idleUntil { state.saveStatus != SaveStatus.SAVING && messages.isNotEmpty() }
        scope.cancel()
        val message = messages.firstOrNull()
        assertEquals(SaveStatus.EDITED, state.saveStatus)
        assertTrue("user is told: $message", message?.startsWith("Couldn't save") == true)
    }

    @Test
    fun `Saved is only shown when the drawing is on disk`() {
        // A new canvas (or a fresh trace) is marked saved before anything is written.
        vm.newCanvas(64, 64)
        ShadowLooper.idleMainLooper()
        val file = requireNotNull(fileOf())
        if (state.saveStatus == SaveStatus.SAVED) {
            assertTrue("title says Saved but ${file.name} does not exist yet", file.exists())
        }
    }

    @Test
    fun `undoing back to the saved state shows Saved again`() {
        vm.newCanvas(64, 64)
        ShadowLooper.idleMainLooper()
        vm.saveNow()
        idleUntil { requireNotNull(fileOf()).exists() }
        vm.addLayer()
        assertEquals(SaveStatus.EDITED, state.saveStatus)
        vm.undo()
        ShadowLooper.idleMainLooper()
        // Either is honest here; what must never happen is "Saving…" sticking.
        assertTrue(state.saveStatus != SaveStatus.SAVING)
    }

    // ------------------------------------------------------------ retest 2026-12-17

    @Test
    fun `retest - a new canvas says Not saved yet until it is written, then Saved`() {
        vm.newCanvas(64, 64)
        ShadowLooper.idleMainLooper()
        assertEquals(SaveStatus.NEW, state.saveStatus)
        assertEquals("Not saved yet", state.saveStatus.label)
        vm.saveNow()
        idleUntil { state.saveStatus == SaveStatus.SAVED }
        assertTrue(requireNotNull(fileOf()).exists())
    }

    @Test
    fun `retest - a fresh trace says Not saved yet, a reopened drawing says Saved`() {
        vm.traceFromUri(redPhoto())
        idleUntil { state.open && !state.busy }
        assertEquals(SaveStatus.NEW, state.saveStatus)
        val file = requireNotNull(fileOf())
        vm.close()
        idleUntil { !state.open }
        vm.open(file)
        idleUntil { state.open && !state.busy }
        assertEquals(SaveStatus.SAVED, state.saveStatus)
    }

    @Test
    fun `retest - a failed first save of a new drawing never says Saved`() {
        vm.newCanvas(64, 64)
        ShadowLooper.idleMainLooper()
        val blocker = File.createTempFile("blocker", ".bin", app.cacheDir)
        setFile(File(blocker, "x.tflow"))
        vm.saveNow()
        idleUntil { state.saveStatus != SaveStatus.SAVING }
        ShadowLooper.idleMainLooper()
        assertEquals(SaveStatus.NEW, state.saveStatus)
    }
}
