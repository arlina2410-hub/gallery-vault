package com.example.gallerypoc.feature.gallery.selection

/** Pure chunking and range resolution shared by multi-select actions and their unit tests. */
object SelectionPolicy {
    /** Multiple chunks keep each `MediaStore.createDeleteRequest` bounded before Binder limits. */
    const val DELETE_CHUNK_SIZE: Int = 100

    /** Upper cap for a single share chooser; extra items are reported to the user. */
    const val MAX_SHARE_ITEMS: Int = 100

    /** Query bind chunk for `IN (...)` statements. */
    const val QUERY_CHUNK_SIZE: Int = 500

    data class SharePlan<T>(
        val shared: List<T>,
        val omittedCount: Int,
    ) {
        val totalCount: Int get() = shared.size + omittedCount
        val wasCapped: Boolean get() = omittedCount > 0
    }

    fun <T> chunks(items: List<T>, size: Int = DELETE_CHUNK_SIZE): List<List<T>> {
        require(size > 0) { "size must be positive" }
        if (items.isEmpty()) return emptyList()
        return items.chunked(size)
    }

    fun <T> sharePlan(items: List<T>, max: Int = MAX_SHARE_ITEMS): SharePlan<T> {
        require(max > 0) { "max must be positive" }
        if (items.size <= max) return SharePlan(items, 0)
        return SharePlan(items.take(max), items.size - max)
    }

    /**
     * Inclusive range between [anchor] and [target] in the DB-ordered key list, across pages that
     * were never loaded into Paging. Returns null when either endpoint is absent (for example a
     * row hidden or filtered out between two drag updates).
     */
    fun <K> resolveRange(keys: List<K>, anchor: K, target: K): Set<K>? {
        val anchorIndex = keys.indexOf(anchor)
        val targetIndex = keys.indexOf(target)
        if (anchorIndex < 0 || targetIndex < 0) return null
        val from = minOf(anchorIndex, targetIndex)
        val to = maxOf(anchorIndex, targetIndex)
        return keys.subList(from, to + 1).toCollection(LinkedHashSet())
    }

    fun <K> resolveRangeOrEndpoints(keys: List<K>, anchor: K, target: K): Set<K> =
        resolveRange(keys, anchor, target) ?: linkedSetOf(anchor, target)
}

/** Pure edge auto-scroll velocity for drag selection (negative scrolls up, positive down). */
object SelectionScroll {
    fun edgeVelocity(
        pointerY: Float,
        topEdgePx: Float,
        bottomEdgePx: Float,
        edgeZonePx: Float,
        maxSpeedPx: Float,
    ): Float {
        if (edgeZonePx <= 0f || maxSpeedPx <= 0f) return 0f
        val topLimit = topEdgePx + edgeZonePx
        val bottomLimit = bottomEdgePx - edgeZonePx
        return when {
            pointerY < topLimit -> -(((topLimit - pointerY) / edgeZonePx).coerceIn(0f, 1f)) * maxSpeedPx
            pointerY > bottomLimit -> (((pointerY - bottomLimit) / edgeZonePx).coerceIn(0f, 1f)) * maxSpeedPx
            else -> 0f
        }
    }
}
