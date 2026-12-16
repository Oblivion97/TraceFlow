package com.traceflow.core.domain

/**
 * Decides which layer thumbnails need redrawing. Layers report a pixel version that changes
 * whenever their pixels do; a thumbnail is stale when its cached version differs.
 */
object ThumbnailPlan {
    /** Ids (in [current] order) whose thumbnail is missing or older than the layer. */
    fun stale(
        current: List<Pair<String, Long>>,
        cached: Map<String, Long>,
    ): List<String> = current.filter { (id, version) -> cached[id] != version }.map { it.first }

    /** Cached ids whose layer no longer exists, so their thumbnails can be dropped. */
    fun removed(
        current: List<Pair<String, Long>>,
        cached: Map<String, Long>,
    ): Set<String> = cached.keys - current.map { it.first }.toSet()
}
