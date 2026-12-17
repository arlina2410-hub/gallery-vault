package com.example.gallerypoc.feature.gallery.search

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Sort choices for search results; only date sorts get date headers. */
enum class GallerySort(val queryName: String) {
    DATE_TAKEN("DATE_TAKEN"),
    DATE_ADDED("DATE_ADDED"),
    NAME("NAME"),
    SIZE("SIZE");

    val showsDateHeaders: Boolean
        get() = this == DATE_TAKEN || this == DATE_ADDED

    companion object {
        fun fromSavedName(name: String?): GallerySort =
            entries.firstOrNull { it.name == name } ?: DATE_TAKEN
    }
}

data class SearchDateRange(
    val fromMs: Long,
    val toMsExclusive: Long,
)

/**
 * Parsed search input: filename/album text with LIKE wildcards escaped plus an optional natural
 * date window. Examples: `March 2025` -> month window; `2025` -> year window.
 */
data class SearchQuery(
    val text: String?,
    val dateRange: SearchDateRange?,
) {
    val isEmpty: Boolean get() = text.isNullOrBlank() && dateRange == null

    /** Pattern for `LIKE :pattern ESCAPE '\'`; blank text matches every row. */
    val likePattern: String
        get() = text.orEmpty().let { value ->
            if (value.isEmpty()) "%" else "%${escapeLike(value)}%"
        }

    companion object {
        fun escapeLike(value: String): String = buildString(value.length) {
            for (ch in value) {
                if (ch == '\\' || ch == '%' || ch == '_') append('\\')
                append(ch)
            }
        }

        fun parse(
            raw: String,
            zoneId: ZoneId,
            locale: Locale = Locale.ENGLISH,
        ): SearchQuery {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return SearchQuery(null, null)
            val collapsed = trimmed.replace(WHITESPACE, " ")

            val full = parseExactDate(collapsed, zoneId, locale)
            if (full != null) return SearchQuery(text = null, dateRange = full)

            val match = findDateMatch(collapsed, locale)
            if (match != null) {
                val range = rangeForMatch(match, zoneId) ?: return SearchQuery(collapsed, null)
                val rest = collapsed.removeRange(match.start, match.endExclusive)
                    .replace(WHITESPACE, " ")
                    .trim()
                return SearchQuery(text = rest.ifEmpty { null }, dateRange = range)
            }
            return SearchQuery(text = collapsed, dateRange = null)
        }

        private fun parseExactDate(
            value: String,
            zoneId: ZoneId,
            locale: Locale,
        ): SearchDateRange? {
            ISO_DAY_FULL.matchEntire(value)?.let { match ->
                val year = match.groupValues[1].toIntOrNull() ?: return@let
                val month = match.groupValues[2].toIntOrNull() ?: return@let
                val day = match.groupValues[3].toIntOrNull() ?: return@let
                return dayRange(year, month, day, zoneId)?.let { return it }
            }
            YEAR_MONTH_FULL.matchEntire(value)?.let { match ->
                val year = match.groupValues[1].toIntOrNull() ?: return@let
                val month = match.groupValues[2].toIntOrNull() ?: return@let
                return monthRange(year, month, zoneId)?.let { return it }
            }
            YEAR_FULL.matchEntire(value)?.let { match ->
                val year = match.groupValues[1].toIntOrNull() ?: return@let
                return yearRange(year, zoneId)?.let { return it }
            }
            MONTH_YEAR_FULL.matchEntire(value)?.let { match ->
                val month = monthNumber(match.groupValues[1], locale) ?: return@let
                val year = match.groupValues[2].toIntOrNull() ?: return@let
                return monthRange(year, month, zoneId)?.let { return it }
            }
            return null
        }

        private fun findDateMatch(value: String, locale: Locale): DateMatch? {
            ISO_DAY_FIND.find(value)?.let { match ->
                val year = match.groupValues[1].toIntOrNull()
                val month = match.groupValues[2].toIntOrNull()
                val day = match.groupValues[3].toIntOrNull()
                if (year != null && month != null && day != null &&
                    runCatching { LocalDate.of(year, month, day) }.isSuccess
                ) {
                    return DateMatch(match.range.first, match.range.last + 1, DateKind.DAY, year, month, day)
                }
            }
            YEAR_MONTH_FIND.find(value)?.let { match ->
                val year = match.groupValues[1].toIntOrNull()
                val month = match.groupValues[2].toIntOrNull()
                if (year != null && month != null && month in 1..12 && year in YEAR_RANGE) {
                    return DateMatch(match.range.first, match.range.last + 1, DateKind.MONTH, year, month, 1)
                }
            }
            monthYearRegex(locale).find(value)?.let { match ->
                val month = monthNumber(match.groupValues[1], locale)
                val year = match.groupValues[2].toIntOrNull()
                if (month != null && year != null && year in YEAR_RANGE) {
                    return DateMatch(match.range.first, match.range.last + 1, DateKind.MONTH, year, month, 1)
                }
            }
            YEAR_FIND.find(value)?.let { match ->
                val year = match.groupValues[1].toIntOrNull()
                if (year != null && year in YEAR_RANGE) {
                    return DateMatch(match.range.first, match.range.last + 1, DateKind.YEAR, year, 1, 1)
                }
            }
            return null
        }

        private fun rangeForMatch(match: DateMatch, zoneId: ZoneId): SearchDateRange? =
            when (match.kind) {
                DateKind.DAY -> dayRange(match.year, match.month, match.day, zoneId)
                DateKind.MONTH -> monthRange(match.year, match.month, zoneId)
                DateKind.YEAR -> yearRange(match.year, zoneId)
            }

        private fun dayRange(
            year: Int,
            month: Int,
            day: Int,
            zoneId: ZoneId,
        ): SearchDateRange? {
            if (year !in YEAR_RANGE) return null
            val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
            return SearchDateRange(
                fromMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                toMsExclusive = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
            )
        }

        private fun monthRange(year: Int, month: Int, zoneId: ZoneId): SearchDateRange? {
            if (year !in YEAR_RANGE || month !in 1..12) return null
            val start = YearMonth.of(year, month).atDay(1)
            val end = YearMonth.of(year, month).plusMonths(1).atDay(1)
            return SearchDateRange(
                fromMs = start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                toMsExclusive = end.atStartOfDay(zoneId).toInstant().toEpochMilli(),
            )
        }

        private fun yearRange(year: Int, zoneId: ZoneId): SearchDateRange? {
            if (year !in YEAR_RANGE) return null
            val start = LocalDate.of(year, 1, 1)
            val end = LocalDate.of(year + 1, 1, 1)
            return SearchDateRange(
                fromMs = start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                toMsExclusive = end.atStartOfDay(zoneId).toInstant().toEpochMilli(),
            )
        }

        private fun monthNumber(token: String, locale: Locale): Int? {
            val normalized = token.trim().trimEnd('.').lowercase(locale)
            if (normalized.isEmpty()) return null
            val locales = listOf(locale, Locale.ENGLISH).distinct()
            for (month in Month.values()) {
                for (candidateLocale in locales) {
                    val full = month.getDisplayName(TextStyle.FULL, candidateLocale).lowercase(locale)
                    val short = month.getDisplayName(TextStyle.SHORT, candidateLocale).lowercase(locale)
                    if (normalized == full || normalized == short) return month.value
                }
            }
            return null
        }

        private fun monthYearRegex(locale: Locale): Regex {
            val names = buildSet {
                for (month in Month.values()) {
                    for (candidateLocale in listOf(locale, Locale.ENGLISH)) {
                        add(month.getDisplayName(TextStyle.FULL, candidateLocale))
                        add(month.getDisplayName(TextStyle.SHORT, candidateLocale))
                    }
                }
            }.sortedByDescending { it.length }
                .joinToString("|") { Regex.escape(it) }
            return Regex(
                pattern = "(?i)(?<![\\p{L}\\p{N}_])($names)\\.?\\s*,?\\s+(\\d{4})(?![\\p{L}\\p{N}_])",
            )
        }

        private enum class DateKind { DAY, MONTH, YEAR }

        private data class DateMatch(
            val start: Int,
            val endExclusive: Int,
            val kind: DateKind,
            val year: Int,
            val month: Int,
            val day: Int,
        )

        private val YEAR_RANGE = 1900..2200
        private val WHITESPACE = Regex("\\s+")
        private val ISO_DAY_FULL = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")
        private val YEAR_MONTH_FULL = Regex("""^(\d{4})-(\d{1,2})$""")
        private val YEAR_FULL = Regex("""^(\d{4})$""")
        private val MONTH_YEAR_FULL = Regex("""^([\p{L}.]+)\s*,?\s+(\d{4})$""")
        private val ISO_DAY_FIND = Regex("""(?<![\p{L}\p{N}_-])(\d{4})-(\d{1,2})-(\d{1,2})(?![\p{L}\p{N}_-])""")
        private val YEAR_MONTH_FIND = Regex("""(?<![\p{L}\p{N}_-])(\d{4})-(\d{1,2})(?![\p{L}\p{N}_-])""")
        private val YEAR_FIND = Regex("""(?<![\p{L}\p{N}_-])(\d{4})(?![\p{L}\p{N}_-])""")
    }
}

/** Flat list row for search results: date headers are only inserted for date sorts. */
sealed interface SearchListItem {
    data class Header(val date: LocalDate) : SearchListItem
    data class Media(val entity: LocalMediaEntity) : SearchListItem
}

object SearchListBuilder {
    fun dateFor(entity: LocalMediaEntity, sort: GallerySort, zoneId: ZoneId): LocalDate? =
        when (sort) {
            GallerySort.DATE_TAKEN -> Instant.ofEpochMilli(entity.sortTimeMs)
                .atZone(zoneId)
                .toLocalDate()

            GallerySort.DATE_ADDED -> Instant.ofEpochMilli(entity.dateAddedSec * 1_000L)
                .atZone(zoneId)
                .toLocalDate()

            GallerySort.NAME, GallerySort.SIZE -> null
        }

    fun build(
        items: List<LocalMediaEntity>,
        sort: GallerySort,
        zoneId: ZoneId,
    ): List<SearchListItem> {
        if (!sort.showsDateHeaders) return items.map(SearchListItem::Media)
        val rows = ArrayList<SearchListItem>(items.size + 4)
        var lastDate: LocalDate? = null
        for (item in items) {
            val date = dateFor(item, sort, zoneId) ?: continue
            if (date != lastDate) {
                rows += SearchListItem.Header(date)
                lastDate = date
            }
            rows += SearchListItem.Media(item)
        }
        return rows
    }
}
