package com.traceflow.core.data

import com.traceflow.core.domain.model.LayerProps
import com.traceflow.core.domain.model.LayerTransform
import com.traceflow.core.domain.model.LayerType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The `manifest.json` inside a `.tflow` file. Layers are ordered bottom to top. */
@Serializable
data class ProjectManifest(
    val formatVersion: Int = CURRENT_VERSION,
    val name: String,
    val width: Int,
    val height: Int,
    val activeLayerId: String? = null,
    val layers: List<LayerEntry>,
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

@Serializable
data class LayerEntry(
    val id: String,
    val name: String,
    val type: String = LayerType.RASTER.name,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val excludeFromExport: Boolean = false,
    val grayscale: Boolean = false,
    /** Placement of the original image in `refs/<id>.png`, for reference layers. */
    val transform: TransformEntry? = null,
)

@Serializable
data class TransformEntry(
    val centerX: Float,
    val centerY: Float,
    val scale: Float,
    val rotation: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
)

object ManifestCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }

    fun encode(manifest: ProjectManifest): String = json.encodeToString(ProjectManifest.serializer(), manifest)

    fun decode(text: String): ProjectManifest {
        val m = json.decodeFromString(ProjectManifest.serializer(), text)
        require(m.formatVersion <= ProjectManifest.CURRENT_VERSION) {
            "Project was made by a newer TraceFlow (format ${m.formatVersion})"
        }
        require(m.width > 0 && m.height > 0) { "Invalid canvas size ${m.width}x${m.height}" }
        return m
    }

    fun toEntry(p: LayerProps) =
        LayerEntry(
            id = p.id,
            name = p.name,
            type = p.type.name,
            opacity = p.opacity,
            visible = p.visible,
            locked = p.locked,
            excludeFromExport = p.excludeFromExport,
            grayscale = p.grayscale,
            transform =
                p.transform?.let {
                    TransformEntry(
                        it.centerX,
                        it.centerY,
                        it.scale,
                        it.rotation,
                        it.flipH,
                        it.flipV,
                    )
                },
        )

    fun toProps(e: LayerEntry) =
        LayerProps(
            id = e.id,
            name = e.name,
            type = LayerType.entries.firstOrNull { it.name == e.type } ?: LayerType.RASTER,
            opacity = e.opacity.coerceIn(0f, 1f),
            visible = e.visible,
            locked = e.locked,
            excludeFromExport = e.excludeFromExport,
            grayscale = e.grayscale,
            transform =
                e.transform
                    ?.takeIf { it.scale > 0f && it.scale.isFinite() && it.centerX.isFinite() && it.centerY.isFinite() }
                    ?.let { LayerTransform(it.centerX, it.centerY, it.scale, it.rotation, it.flipH, it.flipV) },
        )
}
