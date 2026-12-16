package com.traceflow.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.traceflow.core.domain.MemoryBudget
import com.traceflow.core.domain.model.LayerProps
import com.traceflow.core.engine.Editor
import com.traceflow.core.engine.Layer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.coroutines.CoroutineContext

data class ProjectInfo(val file: File, val name: String, val modified: Long)

/**
 * One layer to write. [copy] must run on the editor's thread; it returns a private copy of the
 * pixels that is then compressed on a background thread. [source] is a reference layer's original:
 * it is immutable and never drawn into, so it is safe to compress without copying.
 */
class LayerCapture(val props: LayerProps, val source: Bitmap? = null, val copy: () -> Bitmap)

/** Everything needed to write a project, captured on the main thread. */
class ProjectSnapshot(
    val manifest: ProjectManifest,
    val layers: List<LayerCapture>,
    val thumbnail: Bitmap,
)

/**
 * Reads and writes `.tflow` projects (ZIP: manifest.json + layers/<id>.png + thumb.png)
 * in the app's private storage.
 *
 * Crash safety (never lose user work): a save writes `X.tflow.tmp` and syncs it to disk, moves the
 * previous good file aside to `X.tflow.bak`, renames the temp file into place, then deletes the
 * backup. Whatever step a crash interrupts, [recover] finds either the old or the new complete file.
 */
class ProjectStore(
    val dir: File,
    /** Where layer copies are taken: the editor's (main) thread in the app; tests run inline. */
    private val copyContext: CoroutineContext = Dispatchers.Main.immediate,
) {
    constructor(context: Context) : this(File(context.filesDir, "projects"))

    init {
        dir.mkdirs()
    }

    fun list(): List<ProjectInfo> =
        (dir.listFiles { f -> f.isFile && f.extension == EXT } ?: emptyArray())
            .sortedByDescending { it.lastModified() }
            .map { ProjectInfo(it, it.nameWithoutExtension, it.lastModified()) }

    /** A file name that doesn't exist yet, e.g. "Drawing 3.tflow". */
    fun newFile(baseName: String): File {
        val clean = baseName.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "Drawing" }
        var f = File(dir, "$clean.$EXT")
        var n = 2
        while (f.exists() || tmpOf(f).exists() || bakOf(f).exists()) {
            f = File(dir, "$clean $n.$EXT")
            n++
        }
        return f
    }

    /**
     * Call on the main thread. Captures the layer list and a thumbnail now; pixels are copied one
     * layer at a time during [save], so saving never needs a second copy of the whole document.
     */
    fun snapshot(editor: Editor): ProjectSnapshot =
        ProjectSnapshot(
            manifest =
                ProjectManifest(
                    name = editor.name,
                    width = editor.width,
                    height = editor.height,
                    activeLayerId = editor.activeLayerId,
                    layers = editor.layers.map { ManifestCodec.toEntry(it.props) },
                ),
            layers =
                editor.layers.map { layer ->
                    LayerCapture(layer.props, layer.source) { layer.bitmap.copy(Bitmap.Config.ARGB_8888, false) }
                },
            thumbnail = editor.thumbnail(),
        )

    /**
     * Saves crash-safely (see class doc). [openOutput] exists so tests can inject a stream that
     * fails half-way; production code uses a real file stream that is synced before the rename.
     */
    suspend fun save(
        file: File,
        snap: ProjectSnapshot,
        openOutput: (File) -> OutputStream = { FileOutputStream(it) },
    ) = withContext(Dispatchers.IO) {
        fileLock.withLock {
            val tmp = tmpOf(file)
            val bak = bakOf(file)
            try {
                openOutput(tmp).use { raw ->
                    val zip = ZipOutputStream(raw.buffered())
                    writeZip(zip, snap)
                    zip.finish()
                    zip.flush()
                    (raw as? FileOutputStream)?.fd?.sync()
                }
            } catch (t: Throwable) {
                // The previous version is untouched; just drop the partial write.
                tmp.delete()
                throw t
            }
            if (file.exists()) {
                bak.delete()
                if (!file.renameTo(bak)) {
                    tmp.delete()
                    error("Could not replace ${file.name}")
                }
            }
            if (!tmp.renameTo(file)) {
                // Put the old version back so the user never ends up with nothing.
                if (bak.exists()) bak.renameTo(file)
                error("Could not save ${file.name}")
            }
            bak.delete()
        }
    }

    private suspend fun writeZip(
        zip: ZipOutputStream,
        snap: ProjectSnapshot,
    ) {
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(ManifestCodec.encode(snap.manifest).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        for (capture in snap.layers) {
            val bmp = withContext(copyContext) { capture.copy() }
            try {
                zip.putNextEntry(ZipEntry("layers/${capture.props.id}.png"))
                bmp.compress(Bitmap.CompressFormat.PNG, 100, zip)
                zip.closeEntry()
            } finally {
                bmp.recycle()
            }
            capture.source?.let { src ->
                zip.putNextEntry(ZipEntry("$REFS${capture.props.id}.png"))
                src.compress(Bitmap.CompressFormat.PNG, 100, zip)
                zip.closeEntry()
            }
        }
        zip.putNextEntry(ZipEntry(THUMB))
        snap.thumbnail.compress(Bitmap.CompressFormat.PNG, 100, zip)
        zip.closeEntry()
    }

    /**
     * Cleans up after a crash mid-save. Safe to call any time: it waits for running saves.
     * Rules, per project name:
     * - the real file exists: leftovers (`.tmp`, `.bak`) are stale, delete them;
     * - no real file, but a complete `.tmp`: the crash hit after it was fully written, promote it;
     * - otherwise restore `.bak` if there is one; an incomplete `.tmp` is deleted.
     * Returns the names of projects that were restored.
     */
    suspend fun recover(): List<String> =
        withContext(Dispatchers.IO) {
            fileLock.withLock { recoverLocked() }
        }

    private fun recoverLocked(): List<String> {
        val restored = mutableListOf<String>()
        val leftovers =
            dir.listFiles { f -> f.isFile && (f.name.endsWith(TMP_SUFFIX) || f.name.endsWith(BAK_SUFFIX)) }
                ?: return restored
        val targets = leftovers.map { File(dir, it.name.removeSuffix(TMP_SUFFIX).removeSuffix(BAK_SUFFIX)) }.toSet()
        for (target in targets) {
            val tmp = tmpOf(target)
            val bak = bakOf(target)
            when {
                target.exists() -> Unit
                tmp.exists() && isCompleteProject(tmp) && tmp.renameTo(target) ->
                    restored += target.nameWithoutExtension
                bak.exists() && bak.renameTo(target) -> restored += target.nameWithoutExtension
            }
            tmp.delete()
            bak.delete()
        }
        return restored
    }

    /** True when the file is a readable project whose every layer image is present. */
    fun isCompleteProject(f: File): Boolean =
        runCatching {
            ZipFile(f).use { zip ->
                val entry = zip.getEntry(MANIFEST) ?: return false
                val manifest =
                    ManifestCodec.decode(
                        zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) },
                    )
                manifest.layers.all { zip.getEntry("layers/${it.id}.png") != null } && zip.getEntry(THUMB) != null
            }
        }.getOrDefault(false)

    /**
     * Opens a project. [budget] limits how many layers can be added and how much undo history is
     * kept; a project from a bigger device still opens, it just can't grow.
     */
    suspend fun load(
        file: File,
        budget: MemoryBudget? = null,
    ): Editor =
        withContext(Dispatchers.IO) {
            ZipFile(file).use { zip ->
                val manifestEntry = zip.getEntry(MANIFEST) ?: error("Not a TraceFlow project")
                val manifest =
                    ManifestCodec.decode(
                        zip.getInputStream(manifestEntry).use { it.readBytes().toString(Charsets.UTF_8) },
                    )
                val opts =
                    BitmapFactory.Options().apply {
                        inMutable = true
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                val layers =
                    manifest.layers.map { entry ->
                        val props = ManifestCodec.toProps(entry)
                        val decoded =
                            zip.getEntry("layers/${entry.id}.png")?.let { e ->
                                zip.getInputStream(e).use { BitmapFactory.decodeStream(it, null, opts) }
                            }
                        // Originals stay immutable: they are only ever read from.
                        val source =
                            if (props.transform != null) {
                                zip.getEntry("$REFS${entry.id}.png")?.let {
                                        e ->
                                    zip.getInputStream(e).use { BitmapFactory.decodeStream(it) }
                                }
                            } else {
                                null
                            }
                        Layer(
                            if (source == null) props.copy(transform = null) else props,
                            fitToCanvas(decoded, manifest.width, manifest.height),
                            source,
                        )
                    }
                Editor.restore(
                    manifest.width,
                    manifest.height,
                    manifest.name,
                    layers,
                    manifest.activeLayerId,
                    maxLayers =
                        budget?.maxLayers(manifest.width, manifest.height)?.coerceAtLeast(layers.size)
                            ?: Editor.MAX_LAYERS,
                    undoBudgetBytes = budget?.undoBytes ?: Long.MAX_VALUE,
                )
            }
        }

    suspend fun thumbnail(file: File): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                ZipFile(file).use { zip ->
                    zip.getEntry(THUMB)?.let { e -> zip.getInputStream(e).use { BitmapFactory.decodeStream(it) } }
                }
            }.getOrNull()
        }

    fun delete(file: File) = file.delete()

    fun rename(
        file: File,
        newName: String,
    ): File? {
        val target = newFile(newName)
        return if (file.renameTo(target)) target else null
    }

    /** Ensures a mutable bitmap of exactly the canvas size (blank if missing). */
    private fun fitToCanvas(
        src: Bitmap?,
        w: Int,
        h: Int,
    ): Bitmap {
        if (src != null && src.isMutable && src.hasSize(w, h)) return src
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (src != null) Canvas(out).drawBitmap(src, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun Bitmap.hasSize(
        w: Int,
        h: Int,
    ) = width == w && height == h

    private fun tmpOf(f: File) = File(f.parentFile, f.name + TMP_SUFFIX)

    private fun bakOf(f: File) = File(f.parentFile, f.name + BAK_SUFFIX)

    companion object {
        const val EXT = "tflow"
        private const val TMP_SUFFIX = ".tmp"
        private const val BAK_SUFFIX = ".bak"

        /** One lock for the whole process: recovery must never see a save that is still writing. */
        private val fileLock = Mutex()
        private const val MANIFEST = "manifest.json"
        private const val THUMB = "thumb.png"
        private const val REFS = "refs/"
    }
}
