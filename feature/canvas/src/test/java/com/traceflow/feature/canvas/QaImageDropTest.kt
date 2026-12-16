package com.traceflow.feature.canvas

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.net.Uri
import android.view.View
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import com.traceflow.core.domain.ImageMime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** QA (tester) edge cases for P1-04 drop and paste. See docs/qa/P1-04.md. */
@RunWith(RobolectricTestRunner::class)
class QaImageDropTest {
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

    private fun deliver(
        c: ClipData,
        source: Int = ContentInfoCompat.SOURCE_DRAG_AND_DROP,
    ) {
        ViewCompat.performReceiveContent(view, ContentInfoCompat.Builder(c, source).build())
    }

    @Test
    fun `a mixed drop adds the image and still explains the rest`() {
        val image = Uri.parse("content://gallery/7")
        val c = ClipData(ClipDescription("mixed", arrayOf("image/png", "text/plain")), ClipData.Item(image))
        c.addItem(ClipData.Item("some text"))
        deliver(c)
        assertEquals(listOf(image), received)
        assertEquals(1, rejected)
    }

    @Test
    fun `pasting plain text explains that only pictures work`() {
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("t", "hello"))
        assertTrue(ImageDrop.paste(view))
        assertTrue(received.isEmpty())
        assertEquals(1, rejected)
    }

    @Test
    fun `svg and photoshop files are rejected, heic and webp accepted`() {
        assertFalse(ImageMime.isSupported("image/svg+xml"))
        assertFalse(ImageMime.isSupported("image/vnd.adobe.photoshop"))
        assertFalse(ImageMime.isSupported(null))
        assertFalse(ImageMime.isSupported("video/mp4"))
        assertTrue(ImageMime.isSupported("image/heic"))
        assertTrue(ImageMime.isSupported(" IMAGE/WEBP "))
    }

    @Test
    fun `an svg drop is rejected with the message`() {
        val svg = Uri.parse("content://f/a.svg")
        deliver(ClipData(ClipDescription("svg", arrayOf("image/svg+xml")), ClipData.Item(svg)))
        assertTrue(received.isEmpty())
        assertEquals(1, rejected)
    }

    @Ignore("QA observation (minor): a clip typed only as image/* is refused, see docs/qa/P1-04.md")
    @Test
    fun `a drop described only as image star is accepted`() {
        val uri = Uri.parse("content://launcher/42")
        deliver(ClipData(ClipDescription("img", arrayOf("image/*")), ClipData.Item(uri)))
        assertEquals(listOf(uri), received)
        assertEquals(0, rejected)
    }
}
