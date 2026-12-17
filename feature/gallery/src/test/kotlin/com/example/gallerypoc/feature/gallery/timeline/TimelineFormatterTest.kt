package com.example.gallerypoc.feature.gallery.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

class TimelineFormatterTest {
    private val formatter = TimelineFormatter(Locale.UK)
    private val today = LocalDate.of(2026, 12, 17)

    @Test
    fun livingDateOmitsYearForCurrentYearInDayModeAndShowsMonthInMonthMode() {
        assertEquals("17 December", formatter.livingDate(today, today, TimelineLayoutMode.DAY))
        assertEquals(
            "17 December 2025",
            formatter.livingDate(LocalDate.of(2025, 12, 17), today, TimelineLayoutMode.DAY),
        )
        assertEquals("December 2026", formatter.livingDate(today, today, TimelineLayoutMode.MONTH))
        assertEquals(
            "December 2025",
            formatter.livingDate(LocalDate.of(2025, 12, 17), today, TimelineLayoutMode.MONTH),
        )
    }

    @Test
    fun dayHeaderUsesWeekdayAndAddsYearOnlyForOtherYears() {
        assertEquals("Thursday, 17 December", formatter.dayHeader(today, today))
        assertEquals(
            "Wednesday, 17 December 2025",
            formatter.dayHeader(LocalDate.of(2025, 12, 17), today),
        )
    }

    @Test
    fun monthHeaderAndSectionLabelUseFullMonthAndYear() {
        assertEquals("December 2026", formatter.monthHeader(YearMonth.of(2026, 12)))
        assertEquals("January 2025", formatter.monthSectionLabel(YearMonth.of(2025, 1)))
    }

    @Test
    fun scrubBubbleIncludesYearInDayModeAndMonthInMonthMode() {
        assertEquals("17 December 2026", formatter.scrubBubble(today, TimelineLayoutMode.DAY))
        assertEquals("December 2026", formatter.scrubBubble(today, TimelineLayoutMode.MONTH))
    }

    @Test
    fun tileStringsAreLocalizedAndZoneAware() {
        val epochMs = Instant.parse("2026-12-17T00:30:00Z").toEpochMilli()
        val utc = ZoneId.of("UTC")
        val losAngeles = ZoneId.of("America/Los_Angeles")

        assertTrue(formatter.tileDate(epochMs, utc).isNotBlank())
        assertTrue(formatter.tileTime(epochMs, utc).isNotBlank())
        assertTrue(formatter.tileDateTime(epochMs, utc).isNotBlank())
        assertNotEquals(
            formatter.tileDate(epochMs, utc),
            formatter.tileDate(epochMs, losAngeles),
        )
    }

    @Test
    fun videoDurationIsCompactAndPadsSecondsAndMinutes() {
        assertEquals("0:42", formatter.videoDuration(42_000L))
        assertEquals("12:05", formatter.videoDuration(725_999L))
        assertEquals("1:02:03", formatter.videoDuration(3_723_000L))
        assertEquals("10:00:00", formatter.videoDuration(36_000_000L))
    }

    @Test
    fun videoDurationReturnsNullWhenUnknownOrNonPositive() {
        assertNull(formatter.videoDuration(null))
        assertNull(formatter.videoDuration(0L))
        assertNull(formatter.videoDuration(-5_000L))
    }
}
