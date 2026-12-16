package com.traceflow.feature.canvas

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.view.View
import androidx.core.view.ContentInfoCompat
import androidx.core.view.OnReceiveContentListener
import androidx.core.view.ViewCompat
import androidx.draganddrop.DropHelper
import com.traceflow.core.domain.ImageMime

/**
 * Lets people drop images onto the canvas (from Samsung Gallery, the Edge Panel or another app in
 * split screen) and paste them from the clipboard. Every image becomes a reference layer.
 */
object ImageDrop {
    /**
     * Accepts the common non-image families too, on purpose: refusing them at the system level would
     * give no feedback, so instead they arrive here and [onRejected] can explain why nothing happened.
     * (Android forbids a "*" wildcard as the type, so the families are listed.)
     */
    fun install(
        activity: Activity,
        view: View,
        highlightColor: Int,
        onImages: (List<Uri>) -> Unit,
        onRejected: () -> Unit,
    ) {
        val listener =
            OnReceiveContentListener { v, payload ->
                receive(v.context, payload, onImages, onRejected)
                null
            }
        val options =
            DropHelper.Options.Builder()
                .setHighlightColor(highlightColor)
                .setHighlightCornerRadiusPx((16 * activity.resources.displayMetrics.density).toInt())
                .build()
        // DropHelper also requests the drag-and-drop URI permissions for content from other apps.
        DropHelper.configureView(activity, view, ACCEPTED, options, listener)
    }

    private val ACCEPTED = arrayOf("image/*", "text/*", "application/*", "video/*", "audio/*")

    /** Sends the clipboard through the same path as a drop. Returns false when it is empty. */
    fun paste(view: View): Boolean {
        val clipboard = view.context.getSystemService(ClipboardManager::class.java) ?: return false
        val clip = clipboard.primaryClip ?: return false
        if (clip.itemCount == 0) return false
        ViewCompat.performReceiveContent(
            view,
            ContentInfoCompat.Builder(clip, ContentInfoCompat.SOURCE_CLIPBOARD).build(),
        )
        return true
    }

    private fun receive(
        context: Context,
        payload: ContentInfoCompat,
        onImages: (List<Uri>) -> Unit,
        onRejected: () -> Unit,
    ) {
        val clip = payload.clip
        val described = clip.description
        val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        val images =
            uris.filter { uri ->
                // The resolver knows the real type; the clip description is the fallback (e.g. some launchers).
                val type =
                    runCatching { context.contentResolver.getType(uri) }.getOrNull()
                        ?: (0 until described.mimeTypeCount)
                            .map(described::getMimeType)
                            .firstOrNull(ImageMime::isSupported)
                ImageMime.isSupported(type)
            }
        if (images.isNotEmpty()) onImages(images)
        if (images.size < clip.itemCount) onRejected()
    }
}
