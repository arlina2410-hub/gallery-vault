package com.example.gallerypoc.feature.gallery.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class TimelineValuesTest {
    @Test
    fun columnCountsNormalizeInvalidValuesToDefault() {
        assertEquals(listOf(3, 4, 5, 7), ColumnCounts.ALLOWED)
        assertEquals(4, ColumnCounts.DEFAULT)
        for (valid in ColumnCounts.ALLOWED) {
            assertEquals(valid, ColumnCounts.normalize(valid))
        }
        assertEquals(4, ColumnCounts.normalize(0))
        assertEquals(4, ColumnCounts.normalize(2))
        assertEquals(4, ColumnCounts.normalize(6))
        assertEquals(4, ColumnCounts.normalize(-3))
        assertEquals(4, ColumnCounts.normalize(100))
    }

    @Test
    fun layoutModeUsesMonthHeadersOnlyAtSevenColumns() {
        assertEquals(TimelineLayoutMode.DAY, TimelineLayoutMode.forColumns(3))
        assertEquals(TimelineLayoutMode.DAY, TimelineLayoutMode.forColumns(4))
        assertEquals(TimelineLayoutMode.DAY, TimelineLayoutMode.forColumns(5))
        assertEquals(TimelineLayoutMode.MONTH, TimelineLayoutMode.forColumns(7))
        assertEquals(TimelineLayoutMode.DAY, TimelineLayoutMode.forColumns(6))
    }

    @Test
    fun filterNamesRoundTripAndUnknownSavedNamesFallBackToAll() {
        for (filter in TimelineFilter.entries) {
            assertEquals(filter, TimelineFilter.fromSavedName(filter.name))
        }
        assertEquals(TimelineFilter.ALL, TimelineFilter.fromSavedName(null))
        assertEquals(TimelineFilter.ALL, TimelineFilter.fromSavedName(""))
        assertEquals(TimelineFilter.ALL, TimelineFilter.fromSavedName("camera"))
        assertEquals(TimelineFilter.ALL, TimelineFilter.fromSavedName("UNKNOWN"))
    }

    @Test
    fun stableIdsAreNamespacedAndIncludeVolume() {
        assertEquals("media:external_primary:42", MediaKey("external_primary", 42).stableId)
        assertEquals("day:2026-12-17", DayHeaderKey(LocalDate.of(2026, 12, 17)).stableId)
        assertEquals("month:2026-12", MonthHeaderKey(YearMonth.of(2026, 12)).stableId)
        assertTrue(MediaKey("a", 1) != MediaKey("b", 1))
        assertFalse(DayHeaderKey(LocalDate.of(2026, 12, 17)).stableId ==
            MonthHeaderKey(YearMonth.of(2026, 12)).stableId)
    }
}
