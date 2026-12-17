package com.example.gallerypoc.feature.gallery.timeline

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.gallerypoc.core.database.dao.TimelineDao
import kotlinx.coroutines.CancellationException

/**
 * Pages the exact [TimelineLayout] snapshot, ordered by `sort_time_ms DESC, media_store_id DESC`.
 *
 * Keys are flat row indices. Placeholders, scrollbar sizing and jumps use those indices, so
 * there is no second separator pass that could shift item counts or keys.
 */
class TimelinePagingSource(
    private val dao: TimelineDao,
    private val filter: TimelineFilter,
    private val hiddenBucketIds: List<String>,
    private val layout: TimelineLayout,
    private val revision: Long,
    private val onPageLoaded: (Long) -> Unit = {},
) : PagingSource<Int, TimelineRow>() {

    override val jumpingSupported: Boolean = true

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, TimelineRow> {
        if (layout.isEmpty) {
            onPageLoaded(revision)
            return LoadResult.Page(
                data = emptyList(),
                prevKey = null,
                nextKey = null,
                itemsBefore = 0,
                itemsAfter = 0,
            )
        }
        return try {
            val requestedStart = (params.key ?: 0).coerceIn(0, layout.rowCount - 1)
            // Paging loads Refresh with `initialLoadSize` but Prepend/Append with `pageSize`.
            // Starting a refresh on a page boundary lets every prepend end exactly at the current
            // page start; otherwise Paging concatenates pages and silently drops or duplicates rows.
            val start = if (params is PagingSource.LoadParams.Refresh) {
                requestedStart - (requestedStart % PAGE_SIZE)
            } else {
                requestedStart
            }
            val loadSize = params.loadSize.coerceAtLeast(1)
            val end = minOf(layout.rowCount, start + loadSize)
            val slice = layout.entries.subList(start, end)
            val mediaEntries = slice.filterIsInstance<TimelineLayoutEntry.Media>()
            val entities = if (mediaEntries.isEmpty()) {
                emptyList()
            } else {
                dao.page(
                    filter = filter.queryName,
                    hiddenBucketIds = hiddenBucketIds,
                    limit = mediaEntries.size,
                    offset = mediaEntries.first().mediaOrdinal,
                )
            }
            if (entities.size != mediaEntries.size) {
                throw IllegalStateException("Timeline page does not match the layout snapshot")
            }

            val rows = ArrayList<TimelineRow>(slice.size)
            var entityIndex = 0
            for (entry in slice) {
                when (entry) {
                    is TimelineLayoutEntry.Header -> rows += TimelineRow.Header(
                        flatIndex = entry.flatIndex,
                        key = entry.key,
                        isMonthHeader = entry.isMonthHeader,
                        groupMediaCount = entry.groupMediaCount,
                    )

                    is TimelineLayoutEntry.Media -> {
                        val entity = entities[entityIndex++]
                        if (entity.volumeName != entry.key.volumeName ||
                            entity.mediaStoreId != entry.key.mediaStoreId
                        ) {
                            throw IllegalStateException("Timeline page order does not match the layout")
                        }
                        rows += TimelineRow.Media(
                            flatIndex = entry.flatIndex,
                            key = entry.key,
                            entry = entry,
                            entity = entity,
                        )
                    }
                }
            }

            onPageLoaded(revision)
            // Prepend always requests `PAGE_SIZE`, so the predecessor must be a full page that
            // ends at `start`, not a page as large as this (possibly larger) refresh.
            val prevKey = if (start == 0) null else maxOf(0, start - PAGE_SIZE)
            val nextKey = if (end >= layout.rowCount) null else end
            LoadResult.Page(
                data = rows,
                prevKey = prevKey,
                nextKey = nextKey,
                itemsBefore = start,
                itemsAfter = layout.rowCount - end,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            LoadResult.Error(error)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, TimelineRow>): Int? {
        if (layout.isEmpty) return null
        val anchor = state.anchorPosition ?: return null
        return anchor.coerceIn(0, layout.rowCount - 1)
    }

    companion object {
        const val PAGE_SIZE: Int = 60
        const val INITIAL_LOAD_SIZE: Int = 180
        const val PREFETCH_DISTANCE: Int = 30
        const val JUMP_THRESHOLD: Int = 60

        fun pagingConfig(): androidx.paging.PagingConfig = androidx.paging.PagingConfig(
            pageSize = PAGE_SIZE,
            prefetchDistance = PREFETCH_DISTANCE,
            enablePlaceholders = true,
            initialLoadSize = INITIAL_LOAD_SIZE,
            jumpThreshold = JUMP_THRESHOLD,
        )
    }
}
