package com.example.gallerypoc.feature.gallery.timeline

import com.example.gallerypoc.core.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class TimelineLayoutTest {
    private val utc = ZoneId.of("UTC")

    private fun at(iso: String): Long = Instant.parse(iso).toEpochMilli()

    private val rows = listOf(
        sortRow(1, at("2026-12-17T10:00:00Z")),
        sortRow(2, at("2026-12-17T09:00:00Z")),
        sortRow(3, at("2026-12-16T23:00:00Z")),
        sortRow(4, at("2026-12-16T01:00:00Z")),
        sortRow(5, at("2026-11-30T12:00:00Z")),
    )

    @Test
    fun dayModeBuildsExactHeaderPositionsFromLocalDayCounts() {
        val layout = TimelineLayout.build(rows, TimelineLayoutMode.DAY, utc)

        assertEquals(8, layout.rowCount)
        assertEquals(5, layout.mediaCount)
        assertFalse(layout.isEmpty)

        val expectedHeaders = listOf(
            Triple(0, LocalDate.of(2026, 12, 17), 2),
            Triple(3, LocalDate.of(2026, 12, 16), 2),
            Triple(6, LocalDate.of(2026, 11, 30), 1),
        )
        for ((flatIndex, date, count) in expectedHeaders) {
            val entry = layout.entryAt(flatIndex)
            assertTrue("expected day header at $flatIndex: $entry", entry is TimelineLayoutEntry.Header)
            entry as TimelineLayoutEntry.Header
            assertEquals(DayHeaderKey(date), entry.key)
            assertEquals(count, entry.groupMediaCount)
            assertEquals(flatIndex, entry.flatIndex)
            assertFalse(entry.isMonthHeader)
        }

        val mediaEntries = layout.entries.filterIsInstance<TimelineLayoutEntry.Media>()
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), mediaEntries.map { it.key.mediaStoreId })
        assertEquals((0..4).toList(), mediaEntries.map { it.mediaOrdinal })
        assertEquals(listOf(1, 2, 4, 5, 7), mediaEntries.map { it.flatIndex })
        assertEquals(
            listOf(LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 16), LocalDate.of(2026, 11, 30)),
            mediaEntries.map { it.localDate },
        )
    }

    @Test
    fun monthModeGroupsByMonthAndSevenColumnsUseMonthHeaders() {
        val layout = TimelineLayout.build(rows, TimelineLayoutMode.MONTH, utc)

        assertEquals(7, layout.rowCount)
        assertEquals(5, layout.mediaCount)
        val first = layout.entryAt(0) as TimelineLayoutEntry.Header
        assertEquals(MonthHeaderKey(YearMonth.of(2026, 12)), first.key)
        assertEquals(4, first.groupMediaCount)
        assertTrue(first.isMonthHeader)

        val second = layout.entryAt(5) as TimelineLayoutEntry.Header
        assertEquals(MonthHeaderKey(YearMonth.of(2026, 11)), second.key)
        assertEquals(1, second.groupMediaCount)
        assertTrue(second.isMonthHeader)

        assertEquals(
            listOf(1, 2, 3, 4, 6),
            layout.entries.filterIsInstance<TimelineLayoutEntry.Media>().map { it.flatIndex },
        )
    }

    @Test
    fun monthSectionsPointAtTheFirstRowOfEachMonth() {
        val layout = TimelineLayout.build(rows, TimelineLayoutMode.DAY, utc)

        assertEquals(
            listOf(
                MonthSection(YearMonth.of(2026, 12), firstRowIndex = 0, firstMediaOrdinal = 0, mediaCount = 4),
                MonthSection(YearMonth.of(2026, 11), firstRowIndex = 6, firstMediaOrdinal = 4, mediaCount = 1),
            ),
            layout.monthSections,
        )
        assertEquals(0, layout.firstRowOfMonth(YearMonth.of(2026, 12)))
        assertEquals(6, layout.firstRowOfMonth(YearMonth.of(2026, 11)))
        assertNull(layout.firstRowOfMonth(YearMonth.of(2025, 1)))
        assertEquals(YearMonth.of(2026, 12), layout.monthSectionForRow(4)?.yearMonth)
    }

    @Test
    fun adjacentMonthRowsSupportTalkBackMonthNavigation() {
        val layout = TimelineLayout.build(rows, TimelineLayoutMode.DAY, utc)

        assertEquals(6, layout.adjacentMonthRow(0, forward = true))
        assertEquals(0, layout.adjacentMonthRow(7, forward = false))
        assertNull(layout.adjacentMonthRow(0, forward = false))
        assertNull(layout.adjacentMonthRow(7, forward = true))
        assertNull(layout.adjacentMonthRow(999, forward = true))
    }

    @Test
    fun localTimeGroupingRespectsDaylightSavingTransitions() {
        val newYork = ZoneId.of("America/New_York")
        val dstRows = listOf(
            sortRow(1, at("2026-03-08T07:30:00Z")), // 03:30 EDT on 8 March
            sortRow(2, at("2026-03-08T05:30:00Z")), // 00:30 EST on 8 March
            sortRow(3, at("2026-03-08T04:30:00Z")), // 23:30 EST on 7 March
        )

        val layout = TimelineLayout.build(dstRows, TimelineLayoutMode.DAY, newYork)

        assertEquals(5, layout.rowCount)
        val firstHeader = layout.entryAt(0) as TimelineLayoutEntry.Header
        assertEquals(DayHeaderKey(LocalDate.of(2026, 3, 8)), firstHeader.key)
        assertEquals(2, firstHeader.groupMediaCount)
        val secondHeader = layout.entryAt(3) as TimelineLayoutEntry.Header
        assertEquals(DayHeaderKey(LocalDate.of(2026, 3, 7)), secondHeader.key)
        assertEquals(1, secondHeader.groupMediaCount)
    }

    @Test
    fun stableKeysAreUniqueAcrossHeadersMediaAndVolumes() {
        val layout = TimelineLayout.build(
            rows + sortRow(1, at("2026-12-15T12:00:00Z"), volumeName = "sd_card"),
            TimelineLayoutMode.DAY,
            utc,
        )

        val ids = layout.entries.map { it.key.stableId }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(
            2,
            layout.entries.count { entry ->
                val key = entry.key
                key is MediaKey && key.mediaStoreId == 1L
            },
        )
        val sdCardIndex = layout.indexOfKey(MediaKey("sd_card", 1).stableId)
        assertEquals(layout.rowCount - 1, sdCardIndex)
    }

    @Test
    fun scrubProgressCoversTheWholeRangeIncludingLastItem() {
        val layout = TimelineLayout.build(rows, TimelineLayoutMode.DAY, utc)

        assertEquals(0f, layout.progressForRow(1), 0.0001f)
        assertEquals(0.25f, layout.progressForRow(2), 0.0001f)
        assertEquals(0.5f, layout.progressForRow(4), 0.0001f)
        assertEquals(1f, layout.progressForRow(7), 0.0001f)
        assertEquals(7, layout.rowForProgress(1f))
        assertEquals(1, layout.rowForProgress(0f))
        assertEquals(4, layout.rowForProgress(0.5f))
        assertEquals(2, layout.mediaOrdinalForProgress(0.5f))
        assertEquals(4, layout.mediaOrdinalForProgress(2f))
    }

    @Test
    fun singleMediaLayoutNeverDividesByZero() {
        val layout = TimelineLayout.build(listOf(rows.first()), TimelineLayoutMode.DAY, utc)

        assertEquals(2, layout.rowCount)
        assertEquals(0f, layout.progressForRow(0), 0.0001f)
        assertEquals(0f, layout.progressForRow(1), 0.0001f)
        assertEquals(1, layout.rowForProgress(0.8f))
        assertEquals(0, layout.mediaOrdinalForProgress(0.8f))
    }

    @Test
    fun emptyRowsProduceAnEmptyLayout() {
        val layout = TimelineLayout.build(emptyList(), TimelineLayoutMode.DAY, utc)

        assertTrue(layout.isEmpty)
        assertEquals(0, layout.rowCount)
        assertEquals(0, layout.mediaCount)
        assertNull(layout.rowForProgress(0.5f))
        assertEquals(0f, layout.progressForRow(0), 0.0001f)
    }

    @Test
    fun hiddenBucketListUsesSentinelOnlyWhenEmpty() {
        assertEquals(listOf(TimelineLayout.EMPTY_SENTINEL), TimelineLayout.hiddenBucketList(emptySet()))
        assertEquals(setOf("a", "b"), TimelineLayout.hiddenBucketList(setOf("a", "b")).toSet())
    }

    @Test
    fun onThisDayMatchesMonthAndDayFromEarlierYearsOnly() {
        val dayRows = listOf(
            sortRow(10, at("2019-12-17T12:00:00Z")),
            sortRow(11, at("2021-12-17T12:00:00Z"), mediaType = MediaType.VIDEO, generationModified = 7L),
            sortRow(12, at("2026-12-17T12:00:00Z")),
            sortRow(13, at("2020-12-16T12:00:00Z")),
            sortRow(14, at("2020-12-17T12:00:00Z")),
        )

        val memories = onThisDayMemories(dayRows, LocalDate.of(2026, 12, 17), utc)

        assertEquals(3, memories.count)
        assertEquals(listOf(2021, 2020, 2019), memories.years)
        assertEquals(listOf(10L, 11L, 14L), memories.items.map { it.key.mediaStoreId })
        val video = memories.items.first { it.key.mediaStoreId == 11L }
        assertEquals(MediaType.VIDEO, video.mediaType)
        assertEquals(7L, video.generationModified)
        assertEquals("content://media/external_primary/file/11", video.contentUri)
        assertEquals(2021, video.year)
    }

    @Test
    fun onThisDayHandlesLeapDayAndEmptyResults() {
        val leapRows = listOf(
            sortRow(1, at("2024-02-29T12:00:00Z")),
            sortRow(2, at("2025-02-28T12:00:00Z")),
        )

        val memories = onThisDayMemories(leapRows, LocalDate.of(2028, 2, 29), utc)
        assertEquals(listOf(1L), memories.items.map { it.key.mediaStoreId })

        val none = onThisDayMemories(leapRows, LocalDate.of(2028, 2, 27), utc)
        assertTrue(none.isEmpty)
        assertEquals(0, none.count)
    }

    @Test
    fun monthBoundaryDetectionComparesLocalYearMonth() {
        val layout = TimelineLayout.build(rows, TimelineLayoutMode.DAY, utc)

        assertFalse(layout.monthBoundaryCrossed(0, 1))
        assertTrue(layout.monthBoundaryCrossed(5, 6))
        assertFalse(layout.monthBoundaryCrossed(6, 7))
    }
}
