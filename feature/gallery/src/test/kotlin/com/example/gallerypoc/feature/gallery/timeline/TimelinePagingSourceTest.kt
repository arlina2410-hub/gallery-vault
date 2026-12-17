package com.example.gallerypoc.feature.gallery.timeline

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.gallerypoc.core.database.dao.TimelineDao
import com.example.gallerypoc.core.database.dao.TimelineSortRow
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.MediaType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class TimelinePagingSourceTest {
    private val utc = ZoneId.of("UTC")

    private fun at(iso: String): Long = Instant.parse(iso).toEpochMilli()

    private val entities = listOf(
        mediaEntity(1, at("2026-12-17T10:00:00Z")),
        mediaEntity(2, at("2026-12-17T09:00:00Z")),
        mediaEntity(3, at("2026-12-16T23:00:00Z"), mediaType = MediaType.VIDEO),
        mediaEntity(4, at("2026-12-16T01:00:00Z")),
        mediaEntity(5, at("2026-12-15T12:00:00Z")),
    )

    private val layout = TimelineLayout.build(entities.map { it.toSortRow() }, TimelineLayoutMode.DAY, utc)

    private val dayMillis = 86_400_000L
    private val deepEntities = List(500) { index ->
        mediaEntity(
            id = index.toLong() + 1,
            sortTimeMs = at("2026-12-17T10:00:00Z") - index * dayMillis,
        )
    }
    private val deepLayout = TimelineLayout.build(
        deepEntities.map { it.toSortRow() },
        TimelineLayoutMode.DAY,
        utc,
    )

    private fun sourceFor(
        targetLayout: TimelineLayout,
        targetEntities: List<LocalMediaEntity>,
    ): TimelinePagingSource = TimelinePagingSource(
        dao = FakeTimelineDao(targetEntities),
        filter = TimelineFilter.ALL,
        hiddenBucketIds = listOf(TimelineLayout.EMPTY_SENTINEL),
        layout = targetLayout,
        revision = 1L,
    )

    private class FakeTimelineDao(
        private val entities: List<LocalMediaEntity>,
        private val pageOverride: (suspend () -> List<LocalMediaEntity>)? = null,
    ) : TimelineDao {
        override suspend fun page(
            filter: String,
            hiddenBucketIds: List<String>,
            limit: Int,
            offset: Int,
        ): List<LocalMediaEntity> = pageOverride?.invoke() ?: entities.drop(offset).take(limit)

        override suspend fun timelineRows(
            filter: String,
            hiddenBucketIds: List<String>,
        ): List<TimelineSortRow> = emptyList()

        override fun observeTimelineRows(
            filter: String,
            hiddenBucketIds: List<String>,
        ): Flow<List<TimelineSortRow>> = flowOf(emptyList())

        override fun observeFilteredMedia(
            filter: String,
            hiddenBucketIds: List<String>,
        ): Flow<List<LocalMediaEntity>> = flowOf(entities)
    }

    @Test
    fun loadReturnsHeadersAndMediaWithExactPlaceholderCounts() = runBlocking {
        val source = TimelinePagingSource(
            dao = FakeTimelineDao(entities),
            filter = TimelineFilter.ALL,
            hiddenBucketIds = listOf(TimelineLayout.EMPTY_SENTINEL),
            layout = layout,
            revision = 3L,
        )

        assertTrue(source.jumpingSupported)

        val first = source.load(
            PagingSource.LoadParams.Refresh(key = 0, loadSize = 3, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertEquals(3, first.data.size)
        val header = first.data[0] as TimelineRow.Header
        assertEquals(DayHeaderKey(LocalDate.of(2026, 12, 17)), header.key)
        assertEquals(TimelineRow.CONTENT_TYPE_DAY_HEADER, header.contentType)
        assertEquals(2, header.groupMediaCount)
        val firstMedia = first.data[1] as TimelineRow.Media
        assertEquals(MediaKey("external_primary", 1), firstMedia.key)
        assertEquals(TimelineRow.CONTENT_TYPE_PHOTO, firstMedia.contentType)
        assertEquals(1L, firstMedia.entity.mediaStoreId)
        assertNull(first.prevKey)
        assertEquals(3, first.nextKey)
        assertEquals(0, first.itemsBefore)
        assertEquals(layout.rowCount - 3, first.itemsAfter)

        val second = source.load(
            PagingSource.LoadParams.Append(key = 3, loadSize = 2, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertEquals(2, second.data.size)
        val secondHeader = second.data[0] as TimelineRow.Header
        assertEquals(DayHeaderKey(LocalDate.of(2026, 12, 16)), secondHeader.key)
        val video = second.data[1] as TimelineRow.Media
        assertEquals(3L, video.entity.mediaStoreId)
        assertEquals(TimelineRow.CONTENT_TYPE_VIDEO, video.contentType)
        assertEquals(5, second.nextKey)
        assertEquals(3, second.itemsBefore)
        assertEquals(3, second.itemsAfter)

        val last = source.load(
            PagingSource.LoadParams.Append(key = 5, loadSize = 10, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertEquals(3, last.data.size)
        assertNull(last.nextKey)
        assertEquals(5, last.itemsBefore)
        assertEquals(0, last.itemsAfter)
        val lastAll = source.load(
            PagingSource.LoadParams.Refresh(key = 0, loadSize = 100, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertEquals(layout.rowCount, lastAll.data.size)
        assertEquals(0, lastAll.itemsBefore)
        assertEquals(0, lastAll.itemsAfter)
    }

    @Test
    fun everyRowHasAUniqueStableKeyAndContentType() = runBlocking {
        val requestedKeys = mutableListOf<Int>()
        val source = TimelinePagingSource(
            dao = FakeTimelineDao(entities),
            filter = TimelineFilter.ALL,
            hiddenBucketIds = listOf(TimelineLayout.EMPTY_SENTINEL),
            layout = layout,
            revision = 1L,
            onPageLoaded = { requestedKeys += 0 },
        )
        val page = source.load(
            PagingSource.LoadParams.Refresh(key = 0, loadSize = 100, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        val keys = page.data.map { it.key.stableId }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(layout.rowCount, keys.size)
        assertTrue(page.data.all { it.flatIndex == page.data.indexOf(it) })
        assertEquals(
            setOf(
                TimelineRow.CONTENT_TYPE_DAY_HEADER,
                TimelineRow.CONTENT_TYPE_PHOTO,
                TimelineRow.CONTENT_TYPE_VIDEO,
            ),
            page.data.map { it.contentType }.toSet(),
        )
        assertEquals(1, requestedKeys.size)
    }

    @Test
    fun mismatchBetweenLayoutAndDatabaseReturnsError() = runBlocking {
        val source = TimelinePagingSource(
            dao = FakeTimelineDao(entities, pageOverride = { emptyList() }),
            filter = TimelineFilter.ALL,
            hiddenBucketIds = listOf(TimelineLayout.EMPTY_SENTINEL),
            layout = layout,
            revision = 1L,
        )
        val result = source.load(
            PagingSource.LoadParams.Refresh(key = 0, loadSize = 3, placeholdersEnabled = true),
        )
        assertTrue("expected error, got $result", result is PagingSource.LoadResult.Error)
    }

    @Test
    fun emptyLayoutReturnsEmptyTerminalPageWithoutQuerying() = runBlocking {
        var loadedRevision = -1L
        val emptyLayout = TimelineLayout.build(emptyList(), TimelineLayoutMode.DAY, utc)
        val source = TimelinePagingSource(
            dao = FakeTimelineDao(emptyList(), pageOverride = { error("must not query") }),
            filter = TimelineFilter.ALL,
            hiddenBucketIds = listOf(TimelineLayout.EMPTY_SENTINEL),
            layout = emptyLayout,
            revision = 9L,
            onPageLoaded = { loadedRevision = it },
        )
        val page = source.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertTrue(page.data.isEmpty())
        assertNull(page.prevKey)
        assertNull(page.nextKey)
        assertEquals(0, page.itemsBefore)
        assertEquals(0, page.itemsAfter)
        assertEquals(9L, loadedRevision)
    }

    @Test
    fun deepRefreshStartsOnAPageBoundaryAndPrependEndsAtRefreshStart() = runBlocking {
        val source = sourceFor(deepLayout, deepEntities)
        val refresh = source.load(
            PagingSource.LoadParams.Refresh(key = 300, loadSize = 180, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page

        assertEquals(300, refresh.itemsBefore)
        assertEquals(deepLayout.rowCount - 480, refresh.itemsAfter)
        assertEquals(240, refresh.prevKey)
        assertEquals(480, refresh.nextKey)
        assertEquals(300, refresh.data.first().flatIndex)
        assertEquals(479, refresh.data.last().flatIndex)

        val prepend = source.load(
            PagingSource.LoadParams.Prepend(
                key = refresh.prevKey!!,
                loadSize = 60,
                placeholdersEnabled = true,
            ),
        ) as PagingSource.LoadResult.Page

        assertEquals(240, prepend.itemsBefore)
        assertEquals(60, prepend.data.size)
        assertEquals(240, prepend.data.first().flatIndex)
        assertEquals(299, prepend.data.last().flatIndex)
        assertEquals(refresh.itemsBefore, prepend.itemsBefore + prepend.data.size)
    }

    @Test
    fun refreshAtANonAlignedAnchorStillStartsOnAPageBoundary() = runBlocking {
        val source = sourceFor(deepLayout, deepEntities)
        val refresh = source.load(
            PagingSource.LoadParams.Refresh(key = 310, loadSize = 180, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page

        assertEquals(300, refresh.itemsBefore)
        assertEquals(300, refresh.data.first().flatIndex)
        assertEquals(479, refresh.data.last().flatIndex)
        assertEquals(240, refresh.prevKey)
        assertEquals(480, refresh.nextKey)
    }

    @Test
    fun refreshInsideTheFirstPageStartsAtZeroSoPrependCannotOverlap() = runBlocking {
        val source = sourceFor(deepLayout, deepEntities)
        val refresh = source.load(
            PagingSource.LoadParams.Refresh(key = 10, loadSize = 180, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page

        assertEquals(0, refresh.itemsBefore)
        assertEquals(0, refresh.data.first().flatIndex)
        assertNull(refresh.prevKey)
    }

    @Test
    fun prependChainCoversRowsBackToTheStartWithoutGapsOrOverlaps() = runBlocking {
        val source = sourceFor(deepLayout, deepEntities)
        var page = source.load(
            PagingSource.LoadParams.Refresh(key = 300, loadSize = 180, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        var expectedStart = 300

        while (true) {
            val prevKey = page.prevKey ?: break
            assertEquals(expectedStart - 60, prevKey)
            page = source.load(
                PagingSource.LoadParams.Prepend(
                    key = prevKey,
                    loadSize = 60,
                    placeholdersEnabled = true,
                ),
            ) as PagingSource.LoadResult.Page
            expectedStart -= 60
            assertEquals(expectedStart, page.itemsBefore)
            assertEquals(expectedStart, page.data.first().flatIndex)
            assertEquals(expectedStart + 59, page.data.last().flatIndex)
            assertEquals(expectedStart + 60, page.itemsBefore + page.data.size)
        }

        assertEquals(0, expectedStart)
        assertEquals(0, page.itemsBefore)
        assertNull(page.prevKey)
    }

    @Test
    fun appendAfterDeepRefreshContinuesFromTheLastLoadedRow() = runBlocking {
        val source = sourceFor(deepLayout, deepEntities)
        val refresh = source.load(
            PagingSource.LoadParams.Refresh(key = 300, loadSize = 180, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page

        val append = source.load(
            PagingSource.LoadParams.Append(
                key = refresh.nextKey!!,
                loadSize = 60,
                placeholdersEnabled = true,
            ),
        ) as PagingSource.LoadResult.Page

        assertEquals(480, append.itemsBefore)
        assertEquals(480, append.data.first().flatIndex)
        assertEquals(539, append.data.last().flatIndex)
        assertEquals(540, append.nextKey)
    }

    @Test
    fun refreshKeyUsesAnchorPositionAndClampsToLayout() {
        val source = TimelinePagingSource(
            dao = FakeTimelineDao(entities),
            filter = TimelineFilter.ALL,
            hiddenBucketIds = listOf(TimelineLayout.EMPTY_SENTINEL),
            layout = layout,
            revision = 1L,
        )
        val config = TimelinePagingSource.pagingConfig()

        fun state(anchor: Int?) = PagingState<Int, TimelineRow>(
            pages = emptyList(),
            anchorPosition = anchor,
            config = config,
            leadingPlaceholderCount = 0,
        )

        assertEquals(4, source.getRefreshKey(state(4)))
        assertEquals(layout.rowCount - 1, source.getRefreshKey(state(999)))
        assertNull(source.getRefreshKey(state(null)))
    }

    @Test
    fun pagingConfigKeepsPlaceholdersAndJumpingEnabled() {
        val config = TimelinePagingSource.pagingConfig()

        assertTrue(config.enablePlaceholders)
        assertEquals(TimelinePagingSource.PAGE_SIZE, config.pageSize)
        assertEquals(TimelinePagingSource.INITIAL_LOAD_SIZE, config.initialLoadSize)
        assertEquals(TimelinePagingSource.PREFETCH_DISTANCE, config.prefetchDistance)
        assertEquals(TimelinePagingSource.JUMP_THRESHOLD, config.jumpThreshold)
        assertEquals(
            "Refresh must cover whole pages so page keys stay aligned",
            0,
            config.initialLoadSize % config.pageSize,
        )
    }
}
