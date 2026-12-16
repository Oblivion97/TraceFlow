package com.traceflow.core.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.traceflow.core.domain.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

object ImageIO {
    /** Decodes an image from any content Uri, downscaled so its longest side is at most [maxSide]. */
    suspend fun decode(
        context: Context,
        uri: Uri,
        maxSide: Int,
    ): Bitmap =
        withContext(Dispatchers.IO) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                if (longest > maxSide) {
                    val s = maxSide.toFloat() / longest
                    decoder.setTargetSize((w * s).roundToInt().coerceAtLeast(1), (h * s).roundToInt().coerceAtLeast(1))
                }
            }
        }

    /** Saves a PNG to Pictures/TraceFlow (visible in Gallery). No storage permission needed on API 29+. */
    suspend fun exportPng(
        context: Context,
        bitmap: Bitmap,
        displayName: String,
    ): Uri = export(context, bitmap, displayName, ExportFormat.PNG)

    /** Saves [bitmap] in [format] to Pictures/TraceFlow, visible in the phone's Gallery. */
    suspend fun export(
        context: Context,
        bitmap: Bitmap,
        displayName: String,
        format: ExportFormat,
    ): Uri =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val values =
                ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$displayName.${format.extension}")
                    put(MediaStore.Images.Media.MIME_TYPE, format.mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TraceFlow")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            val uri =
                resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create the image file")
            try {
                resolver.openOutputStream(uri)?.use {
                    when (format) {
                        ExportFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                        ExportFormat.JPEG -> bitmap.compress(Bitmap.CompressFormat.JPEG, ExportFormat.JPEG_QUALITY, it)
                    }
                }
                    ?: error("Could not write the image file")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            uri
        }
}
