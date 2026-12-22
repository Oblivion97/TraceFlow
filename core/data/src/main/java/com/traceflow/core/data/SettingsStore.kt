package com.traceflow.core.data

import android.content.Context
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushMemory
import com.traceflow.core.domain.model.DockSide
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * App settings kept in SharedPreferences as one JSON value. Shared by every screen of the process,
 * so a change in Settings shows up in the editor immediately.
 */
class SettingsStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(SettingsCodec.decode(prefs.getString(KEY, null)))
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings get() = _settings.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value).sanitized()
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit().putString(KEY, SettingsCodec.encode(next)).apply()
    }

    companion object {
        private const val PREFS = "settings"
        private const val KEY = "app_settings"

        @Volatile private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) {
                instance ?: SettingsStore(context).also { instance = it }
            }
    }
}

/**
 * JSON form of [AppSettings]. Enums are stored by name and read leniently, so settings written by a
 * newer or older version never stop the app from starting; unknown or missing values fall back to defaults.
 */
object SettingsCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Serializable
    private data class Entry(
        val theme: String? = null,
        val fingerDrawing: Boolean? = null,
        val autosaveSeconds: Int? = null,
        val defaultCanvasWidth: Int? = null,
        val defaultCanvasHeight: Int? = null,
        val stabilizer: Int? = null,
        val pressureCurve: String? = null,
        val brushSizes: Map<String, Float>? = null,
        val brushFlows: Map<String, Float>? = null,
        val sideButton: String? = null,
        val hoverPreview: Boolean? = null,
        val quickTools: Boolean? = null,
        val palmRejection: String? = null,
        val uiMode: String? = null,
        val railSide: String? = null,
        val railOffset: Float? = null,
        val stripSide: String? = null,
        val stripOffset: Float? = null,
        val holdToSnap: Boolean? = null,
        val lowLatencyInk: Boolean? = null,
        val drawingSound: Boolean? = null,
        val brushPreset: String? = null,
        val lastDrawingPreset: String? = null,
        val presetMemory: Map<String, MemoryEntry>? = null,
    )

    @Serializable
    private data class MemoryEntry(
        val size: Float? = null,
        val opacity: Float? = null,
        val flow: Float? = null,
    )

    fun encode(s: AppSettings): String =
        json.encodeToString(
            Entry.serializer(),
            Entry(
                theme = s.theme.name,
                fingerDrawing = s.fingerDrawing,
                autosaveSeconds = s.autosaveSeconds,
                defaultCanvasWidth = s.defaultCanvasWidth,
                defaultCanvasHeight = s.defaultCanvasHeight,
                stabilizer = s.stabilizer,
                pressureCurve = s.pressureCurve.name,
                brushSizes = s.brushSizes.mapKeys { it.key.name },
                brushFlows = s.brushFlows.mapKeys { it.key.name },
                sideButton = s.sideButton.name,
                hoverPreview = s.hoverPreview,
                quickTools = s.quickTools,
                palmRejection = s.palmRejection.name,
                uiMode = s.uiMode.name,
                railSide = s.railSide.name,
                railOffset = s.railOffset,
                stripSide = s.stripSide?.name,
                stripOffset = s.stripOffset,
                holdToSnap = s.holdToSnap,
                lowLatencyInk = s.lowLatencyInk,
                drawingSound = s.drawingSound,
                brushPreset = s.brushPreset,
                lastDrawingPreset = s.lastDrawingPreset,
                presetMemory = s.presetMemory.mapValues { (_, m) -> MemoryEntry(m.size, m.opacity, m.flow) },
            ),
        )

    fun decode(text: String?): AppSettings {
        val d = AppSettings()
        val e = text?.let { runCatching { json.decodeFromString(Entry.serializer(), it) }.getOrNull() } ?: return d
        return AppSettings(
            theme = enumOr(e.theme, d.theme),
            fingerDrawing = e.fingerDrawing ?: d.fingerDrawing,
            autosaveSeconds = e.autosaveSeconds ?: d.autosaveSeconds,
            defaultCanvasWidth = e.defaultCanvasWidth ?: d.defaultCanvasWidth,
            defaultCanvasHeight = e.defaultCanvasHeight ?: d.defaultCanvasHeight,
            stabilizer = e.stabilizer ?: d.stabilizer,
            pressureCurve = enumOr(e.pressureCurve, d.pressureCurve),
            brushSizes = d.brushSizes + byKind(e.brushSizes),
            brushFlows = byKind(e.brushFlows),
            sideButton = enumOr(e.sideButton, d.sideButton),
            hoverPreview = e.hoverPreview ?: d.hoverPreview,
            quickTools = e.quickTools ?: d.quickTools,
            palmRejection = enumOr(e.palmRejection, d.palmRejection),
            uiMode = enumOr(e.uiMode, d.uiMode),
            railSide = enumOr(e.railSide, d.railSide),
            railOffset = e.railOffset ?: d.railOffset,
            stripSide = dockSideOrNull(e.stripSide),
            stripOffset = e.stripOffset ?: d.stripOffset,
            holdToSnap = e.holdToSnap ?: d.holdToSnap,
            lowLatencyInk = e.lowLatencyInk ?: d.lowLatencyInk,
            drawingSound = e.drawingSound ?: d.drawingSound,
            brushPreset = e.brushPreset ?: d.brushPreset,
            lastDrawingPreset = e.lastDrawingPreset ?: d.lastDrawingPreset,
            presetMemory = memories(e.presetMemory),
        ).sanitized()
    }

    /** A per-brush-kind map; kinds this version doesn't know are dropped. */
    private fun byKind(saved: Map<String, Float>?): Map<BrushKind, Float> =
        (saved ?: emptyMap()).mapNotNull { (k, v) -> BrushKind.entries.firstOrNull { it.name == k }?.let { it to v } }
            .toMap()

    /** Each brush's memory; an entry missing a value is dropped (that brush then starts from its defaults). */
    private fun memories(saved: Map<String, MemoryEntry>?): Map<String, BrushMemory> =
        (saved ?: emptyMap()).mapNotNull { (id, m) ->
            val size = m.size ?: return@mapNotNull null
            val opacity = m.opacity ?: return@mapNotNull null
            val flow = m.flow ?: return@mapNotNull null
            id to BrushMemory(size, opacity, flow)
        }.toMap()

    /** A saved edge, or null when none was saved (the strip then follows the rail). */
    private fun dockSideOrNull(name: String?): DockSide? = DockSide.entries.firstOrNull { it.name == name }

    private inline fun <reified E : Enum<E>> enumOr(
        name: String?,
        fallback: E,
    ): E = enumValues<E>().firstOrNull { it.name == name } ?: fallback
}
