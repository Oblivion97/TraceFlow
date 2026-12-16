package com.traceflow.feature.canvas

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.net.Uri
import android.view.View
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** P1-04: dropped/pasted images become references; anything else explains itself. */
@RunWith(RobolectricTestRunner::class)
class ImageDropTest {
    private lateinit var activity: Activity
    private lateinit var view: View
    private val received = mutableListOf<Uri>()
    private var rejected = 0

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        view = View(activity)
        activity.setContentView(view)
        ImageDrop.install(activity, view, 0, onImages = { received += it }, onRejected = { rejected++ })
    }

    private fun clip(
        mime: String,
        vararg uris: Uri,
    ): ClipData {
        val c = ClipData(ClipDescription("drop", arrayOf(mime)), ClipData.Item(uris.first()))
        uris.drop(1).forEach { c.addItem(ClipData.Item(it)) }
        return c
    }

    private fun deliver(
        c: ClipData,
        source: Int = ContentInfoCompat.SOURCE_DRAG_AND_DROP,
    ) {
        ViewCompat.performReceiveContent(view, ContentInfoCompat.Builder(c, source).build())
    }

    @Test
    fun `dropped images are all added`() {
        val a = Uri.parse("content://gallery/1")
        val b = Uri.parse("content://gallery/2")
        deliver(clip("image/jpeg", a, b))
        assertEquals(listOf(a, b), received)
        assertEquals(0, rejected)
    }

    @Test
    fun `text is rejected with a message`() {
        deliver(ClipData.newPlainText("note", "hello"))
        assertTrue(received.isEmpty())
        assertEquals(1, rejected)
    }

    @Test
    fun `unsupported file types are rejected`() {
        deliver(clip("application/pdf", Uri.parse("content://files/doc.pdf")))
        assertTrue(received.isEmpty())
        assertEquals(1, rejected)
    }

    @Test
    fun `paste takes the image from the clipboard`() {
        val uri = Uri.parse("content://gallery/9")
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip("image/png", uri))
        assertTrue(ImageDrop.paste(view))
        assertEquals(listOf(uri), received)
    }

    @Test
    fun `paste with an empty clipboard reports nothing to paste`() {
        activity.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
        assertFalse(ImageDrop.paste(view))
        assertTrue(received.isEmpty())
    }
}
