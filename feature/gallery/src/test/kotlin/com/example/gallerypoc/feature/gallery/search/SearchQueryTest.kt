package com.example.gallerypoc.feature.gallery.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class SearchQueryTest {
    private val utc = ZoneOffset.UTC

    private fun epoch(date: LocalDate): Long =
        date.atStartOfDay(utc).toInstant().toEpochMilli()

    @Test
    fun parsesMonthAndYearNaturalDates() {
        val march = SearchQuery.parse("March 2025", utc, Locale.ENGLISH)
        assertNull(march.text)
        assertEquals(epoch(LocalDate.of(2025, 3, 1)), march.dateRange?.fromMs)
        assertEquals(epoch(LocalDate.of(2025, 4, 1)), march.dateRange?.toMsExclusive)

        val short = SearchQuery.parse("mar 2025", utc, Locale.ENGLISH)
        assertEquals(march.dateRange, short.dateRange)

        val year = SearchQuery.parse("2025", utc, Locale.ENGLISH)
        assertNull(year.text)
        assertEquals(epoch(LocalDate.of(2025, 1, 1)), year.dateRange?.fromMs)
        assertEquals(epoch(LocalDate.of(2026, 1, 1)), year.dateRange?.toMsExclusive)

        val isoDay = SearchQuery.parse("2025-03-15", utc, Locale.ENGLISH)
        assertNull(isoDay.text)
        assertEquals(epoch(LocalDate.of(2025, 3, 15)), isoDay.dateRange?.fromMs)
        assertEquals(epoch(LocalDate.of(2025, 3, 16)), isoDay.dateRange?.toMsExclusive)

        val isoMonth = SearchQuery.parse("2025-03", utc, Locale.ENGLISH)
        assertNull(isoMonth.text)
        assertEquals(march.dateRange, isoMonth.dateRange)

        val collapsed = SearchQuery.parse("  March   2025  ", utc, Locale.ENGLISH)
        assertEquals(march.dateRange, collapsed.dateRange)
    }

    @Test
    fun keepsFilenameAndAlbumTextAlongsideParsedDate() {
        val monthAndText = SearchQuery.parse("beach March 2025", utc, Locale.ENGLISH)
        assertEquals("beach", monthAndText.text)
        assertEquals(epoch(LocalDate.of(2025, 3, 1)), monthAndText.dateRange?.fromMs)

        val dayAndText = SearchQuery.parse("trip 2025-03-15", utc, Locale.ENGLISH)
        assertEquals("trip", dayAndText.text)
        assertEquals(epoch(LocalDate.of(2025, 3, 15)), dayAndText.dateRange?.fromMs)

        val yearAndText = SearchQuery.parse("2025 holiday", utc, Locale.ENGLISH)
        assertEquals("holiday", yearAndText.text)
        assertEquals(epoch(LocalDate.of(2025, 1, 1)), yearAndText.dateRange?.fromMs)
    }

    @Test
    fun filenameWithDigitsOrDateLikeTextIsNotMistakenForDate() {
        val underscore = SearchQuery.parse("IMG_2025.jpg", utc, Locale.ENGLISH)
        assertEquals("IMG_2025.jpg", underscore.text)
        assertNull(underscore.dateRange)

        val letterSuffix = SearchQuery.parse("2025abc", utc, Locale.ENGLISH)
        assertEquals("2025abc", letterSuffix.text)
        assertNull(letterSuffix.dateRange)

        val invalidMonth = SearchQuery.parse("2025-13", utc, Locale.ENGLISH)
        assertEquals("2025-13", invalidMonth.text)
        assertNull(invalidMonth.dateRange)

        val outOfRangeYear = SearchQuery.parse("1800", utc, Locale.ENGLISH)
        assertEquals("1800", outOfRangeYear.text)
        assertNull(outOfRangeYear.dateRange)
    }

    @Test
    fun escapesLikeWildcardsAndBackslashes() {
        assertEquals("a\\%b\\_c\\\\d", SearchQuery.escapeLike("a%b_c\\d"))
        val parsed = SearchQuery.parse("50%", utc, Locale.ENGLISH)
        assertEquals("50%", parsed.text)
        assertEquals("%50\\%%", parsed.likePattern)

        val blank = SearchQuery.parse("   ", utc, Locale.ENGLISH)
        assertTrue(blank.isEmpty)
        assertNull(blank.text)
        assertNull(blank.dateRange)
        assertEquals("%", blank.likePattern)
    }
}
