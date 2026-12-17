package com.example.gallerypoc.feature.gallery.timeline

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * All localized date strings used by the Library. Pure JVM so tests can inject a locale and zone.
 */
class TimelineFormatter(private val locale: Locale = Locale.getDefault()) {
    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", locale)
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
    private val weekdayDayMonth = DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)
    private val weekdayDayMonthYear = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)
    private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", locale)
    private val mediumDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    private val shortTime = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    private val mediumDateTime =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)

    fun livingDate(date: LocalDate, today: LocalDate, mode: TimelineLayoutMode): String = when (mode) {
        TimelineLayoutMode.MONTH -> monthYear.format(date)
        TimelineLayoutMode.DAY ->
            if (date.year == today.year) dayMonth.format(date) else dayMonthYear.format(date)
    }

    fun dayHeader(date: LocalDate, today: LocalDate): String =
        if (date.year == today.year) weekdayDayMonth.format(date) else weekdayDayMonthYear.format(date)

    fun monthHeader(yearMonth: YearMonth): String = monthYear.format(yearMonth.atDay(1))

    fun monthSectionLabel(yearMonth: YearMonth): String = monthYear.format(yearMonth.atDay(1))

    fun scrubBubble(date: LocalDate, mode: TimelineLayoutMode): String = when (mode) {
        TimelineLayoutMode.MONTH -> monthYear.format(date)
        TimelineLayoutMode.DAY -> dayMonthYear.format(date)
    }

    fun tileDate(epochMs: Long, zoneId: ZoneId): String =
        mediumDate.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))

    fun tileTime(epochMs: Long, zoneId: ZoneId): String =
        shortTime.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))

    fun tileDateTime(epochMs: Long, zoneId: ZoneId): String =
        mediumDateTime.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))

    /**
     * Compact video duration with tabular digits: `0:42`, `12:05`, `1:02:03`.
     * Returns null when the duration is unknown.
     */
    fun videoDuration(durationMs: Long?): String? {
        if (durationMs == null || durationMs <= 0L) return null
        val totalSeconds = durationMs / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(locale, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(locale, "%d:%02d", minutes, seconds)
        }
    }
}
