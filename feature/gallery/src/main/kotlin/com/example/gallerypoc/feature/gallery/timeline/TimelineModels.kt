package com.example.gallerypoc.feature.gallery.timeline

import com.example.gallerypoc.core.database.dao.TimelineSortRow
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.MediaType
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

/** The filter chips of the Library timeline. [queryName] is the stable contract with `TimelineDao`. */
enum class TimelineFilter(val queryName: String) {
    ALL("ALL"),
    CAMERA("CAMERA"),
    VIDEOS("VIDEOS"),
    FAVORITES("FAVORITES"),
    SCREENSHOTS("SCREENSHOTS"),
    DOWNLOADS("DOWNLOADS");

    companion object {
        fun fromSavedName(name: String?): TimelineFilter =
            entries.firstOrNull { it.name == name } ?: ALL
    }
}

/** Day headers at 3–5 columns; month headers at 7 columns. */
enum class TimelineLayoutMode {
    DAY,
    MONTH;

    companion object {
        fun forColumns(columns: Int): TimelineLayoutMode = if (columns == 7) MONTH else DAY
    }
}

/** Pinch and overflow-menu column choices, in zoom order. */
object ColumnCounts {
    val ALLOWED: List<Int> = listOf(3, 4, 5, 7)
    const val DEFAULT: Int = 4

    fun normalize(columns: Int): Int = if (columns in ALLOWED) columns else DEFAULT
}

sealed interface TimelineRowKey {
    val stableId: String
}

sealed interface TimelineHeaderKey : TimelineRowKey {
    val yearMonth: YearMonth
}

data class DayHeaderKey(val date: LocalDate) : TimelineHeaderKey {
    override val stableId: String = "day:$date"
    override val yearMonth: YearMonth = YearMonth.from(date)
}

data class MonthHeaderKey(override val yearMonth: YearMonth) : TimelineHeaderKey {
    override val stableId: String = "month:$yearMonth"
}

/** Primary key of `local_media` includes the volume, so media keys do too. */
data class MediaKey(
    val volumeName: String,
    val mediaStoreId: Long,
) : TimelineRowKey {
    override val stableId: String = "media:$volumeName:$mediaStoreId"
}

/** Flat row of the timeline before entity data is attached. */
sealed interface TimelineLayoutEntry {
    val flatIndex: Int
    val key: TimelineRowKey

    data class Header(
        override val flatIndex: Int,
        override val key: TimelineHeaderKey,
        val groupIndex: Int,
        val groupMediaCount: Int,
        val firstMediaOrdinal: Int,
        val isMonthHeader: Boolean,
    ) : TimelineLayoutEntry

    data class Media(
        override val flatIndex: Int,
        override val key: MediaKey,
        val mediaOrdinal: Int,
        val sortTimeMs: Long,
        val localDate: LocalDate,
        val yearMonth: YearMonth,
    ) : TimelineLayoutEntry
}

/** One month present in the timeline, used by the Jump to month sheet. */
data class MonthSection(
    val yearMonth: YearMonth,
    val firstRowIndex: Int,
    val firstMediaOrdinal: Int,
    val mediaCount: Int,
)

/** Data returned to the grid for one paged row. */
sealed interface TimelineRow {
    val flatIndex: Int
    val key: TimelineRowKey
    val contentType: String

    data class Header(
        override val flatIndex: Int,
        override val key: TimelineHeaderKey,
        val isMonthHeader: Boolean,
        val groupMediaCount: Int,
    ) : TimelineRow {
        override val contentType: String =
            if (isMonthHeader) CONTENT_TYPE_MONTH_HEADER else CONTENT_TYPE_DAY_HEADER
    }

    data class Media(
        override val flatIndex: Int,
        override val key: MediaKey,
        val entry: TimelineLayoutEntry.Media,
        val entity: LocalMediaEntity,
    ) : TimelineRow {
        override val contentType: String =
            if (entity.mediaType == MediaType.VIDEO) CONTENT_TYPE_VIDEO else CONTENT_TYPE_PHOTO
    }

    companion object {
        const val CONTENT_TYPE_DAY_HEADER = "timeline_day_header"
        const val CONTENT_TYPE_MONTH_HEADER = "timeline_month_header"
        const val CONTENT_TYPE_PHOTO = "timeline_photo"
        const val CONTENT_TYPE_VIDEO = "timeline_video"
        const val CONTENT_TYPE_PLACEHOLDER = "timeline_placeholder"
    }
}

/** One thumbnail in the "On this day" row; carries enough data for Coil without a second query. */
data class OnThisDayItem(
    val key: MediaKey,
    val contentUri: String,
    val mediaType: MediaType,
    val generationModified: Long,
    val dateModifiedSec: Long,
    val sortTimeMs: Long,
    val year: Int,
    val isFavorite: Boolean = false,
    val durationMs: Long? = null,
)

/** Counts for the "On this day" row, built only from rows already visible to the user. */
data class OnThisDayMemories(
    val items: List<OnThisDayItem>,
    val years: List<Int>,
) {
    val count: Int get() = items.size
    val isEmpty: Boolean get() = items.isEmpty()
}

/**
 * Exact flat layout of the timeline.
 *
 * Headers are ordinary rows in the list; their positions come from the period counts computed
 * from the ordered sort keys, never from Paging's `insertSeparators`. Every row therefore has a
 * stable key and a flat index that can be used for placeholders, jumping and the scrub thumb.
 */
class TimelineLayout private constructor(
    val mode: TimelineLayoutMode,
    val entries: List<TimelineLayoutEntry>,
    val mediaCount: Int,
    val monthSections: List<MonthSection>,
) {
    private val indexByStableId: Map<String, Int> by lazy {
        entries.withIndex().associate { (index, entry) -> entry.key.stableId to index }
    }

    val rowCount: Int get() = entries.size
    val isEmpty: Boolean get() = entries.isEmpty()

    fun entryAt(index: Int): TimelineLayoutEntry? = entries.getOrNull(index)

    fun indexOfKey(stableId: String): Int? = indexByStableId[stableId]

    fun dateForRow(index: Int): LocalDate? = when (val entry = entryAt(index)) {
        is TimelineLayoutEntry.Media -> entry.localDate
        is TimelineLayoutEntry.Header -> when (val key = entry.key) {
            is DayHeaderKey -> key.date
            is MonthHeaderKey -> key.yearMonth.atDay(1)
        }

        null -> null
    }

    fun yearMonthForRow(index: Int): YearMonth? = dateForRow(index)?.let(YearMonth::from)

    /** Zero-based media ordinal represented by [index], including headers that precede a group. */
    fun mediaOrdinalForRow(index: Int): Int? = when (val entry = entryAt(index)) {
        is TimelineLayoutEntry.Media -> entry.mediaOrdinal
        is TimelineLayoutEntry.Header -> entry.firstMediaOrdinal
        null -> null
    }

    fun flatIndexForMediaOrdinal(ordinal: Int): Int? {
        if (ordinal !in 0 until mediaCount) return null
        var low = 0
        var high = entries.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val entry = entries[mid]
            val entryOrdinal = when (entry) {
                is TimelineLayoutEntry.Media -> entry.mediaOrdinal
                is TimelineLayoutEntry.Header -> entry.firstMediaOrdinal
            }
            if (entryOrdinal < ordinal) {
                low = mid + 1
            } else if (entryOrdinal > ordinal) {
                high = mid - 1
            } else {
                return when (entry) {
                    is TimelineLayoutEntry.Media -> entry.flatIndex
                    is TimelineLayoutEntry.Header -> {
                        // The first media row directly follows its header.
                        if (ordinal < mediaCount) entries.getOrNull(mid + 1)?.flatIndex else null
                    }
                }
            }
        }
        return null
    }

    /**
     * Fraction of the media list reached by scrolling to [index], in `[0, 1]`.
     *
     * The first media row is 0 and the last one is 1, so the scrub thumb reaches both ends of its
     * track instead of stopping one row short.
     */
    fun progressForRow(index: Int): Float {
        if (mediaCount == 0) return 0f
        val ordinal = mediaOrdinalForRow(index.coerceIn(0, (rowCount - 1).coerceAtLeast(0))) ?: 0
        if (mediaCount == 1) return 0f
        return (ordinal.toFloat() / (mediaCount - 1).toFloat()).coerceIn(0f, 1f)
    }

    /** Flat row for a scrub fraction in `[0, 1]`; maps to the nearest media row. */
    fun rowForProgress(progress: Float): Int? {
        if (mediaCount == 0) return null
        return flatIndexForMediaOrdinal(mediaOrdinalForProgress(progress))
    }

    /** Media ordinal (and therefore scrub position) for a scrub fraction. */
    fun mediaOrdinalForProgress(progress: Float): Int {
        if (mediaCount == 0) return 0
        if (mediaCount == 1) return 0
        return (progress.coerceIn(0f, 1f) * (mediaCount - 1)).roundToInt()
            .coerceIn(0, mediaCount - 1)
    }

    fun firstRowOfMonth(yearMonth: YearMonth): Int? =
        monthSections.firstOrNull { it.yearMonth == yearMonth }?.firstRowIndex

    fun monthSectionForRow(index: Int): MonthSection? =
        yearMonthForRow(index)?.let { month ->
            monthSections.firstOrNull { it.yearMonth == month }
        }

    /** First row of the next or previous month, for TalkBack month actions on the scrub thumb. */
    fun adjacentMonthRow(index: Int, forward: Boolean): Int? {
        val current = monthSectionForRow(index) ?: return null
        val position = monthSections.indexOf(current)
        val target = if (forward) position + 1 else position - 1
        return monthSections.getOrNull(target)?.firstRowIndex
    }

    fun monthBoundaryCrossed(fromRow: Int, toRow: Int): Boolean =
        yearMonthForRow(fromRow) != yearMonthForRow(toRow)

    companion object {
        const val EMPTY_SENTINEL: String = "\u0000__galleryvault_no_hidden_bucket__"

        fun hiddenBucketList(hiddenBucketIds: Set<String>): List<String> =
            if (hiddenBucketIds.isEmpty()) listOf(EMPTY_SENTINEL) else hiddenBucketIds.toList()

        fun build(
            rows: List<TimelineSortRow>,
            mode: TimelineLayoutMode,
            zoneId: ZoneId,
        ): TimelineLayout {
            if (rows.isEmpty()) return TimelineLayout(mode, emptyList(), 0, emptyList())

            data class Group(
                val key: TimelineHeaderKey,
                val members: MutableList<TimelineSortRow> = mutableListOf(),
            )

            val groups = mutableListOf<Group>()
            for (row in rows) {
                val localDate = Instant.ofEpochMilli(row.sortTimeMs).atZone(zoneId).toLocalDate()
                val headerKey: TimelineHeaderKey = when (mode) {
                    TimelineLayoutMode.DAY -> DayHeaderKey(localDate)
                    TimelineLayoutMode.MONTH -> MonthHeaderKey(YearMonth.from(localDate))
                }
                if (groups.lastOrNull()?.key != headerKey) {
                    groups += Group(headerKey)
                }
                groups.last().members += row
            }

            val entries = ArrayList<TimelineLayoutEntry>(rows.size + groups.size)
            val monthOrder = mutableListOf<YearMonth>()
            val monthFirstRow = mutableMapOf<YearMonth, Int>()
            val monthFirstOrdinal = mutableMapOf<YearMonth, Int>()
            val monthMediaCounts = mutableMapOf<YearMonth, Int>()

            var cursor = 0
            var mediaOrdinal = 0
            for ((groupIndex, group) in groups.withIndex()) {
                val headerFlatIndex = cursor
                cursor += 1
                entries += TimelineLayoutEntry.Header(
                    flatIndex = headerFlatIndex,
                    key = group.key,
                    groupIndex = groupIndex,
                    groupMediaCount = group.members.size,
                    firstMediaOrdinal = mediaOrdinal,
                    isMonthHeader = mode == TimelineLayoutMode.MONTH,
                )
                val headerMonth = group.key.yearMonth
                if (headerMonth !in monthFirstRow) {
                    monthOrder += headerMonth
                    monthFirstRow[headerMonth] = headerFlatIndex
                    monthFirstOrdinal[headerMonth] = mediaOrdinal
                }

                for (row in group.members) {
                    val localDate = Instant.ofEpochMilli(row.sortTimeMs).atZone(zoneId).toLocalDate()
                    val yearMonth = YearMonth.from(localDate)
                    if (yearMonth !in monthFirstRow) {
                        // A month header can precede the first media month only in odd data sets;
                        // keep the section pointing at the first row of the month.
                        monthOrder += yearMonth
                        monthFirstRow[yearMonth] = cursor
                        monthFirstOrdinal[yearMonth] = mediaOrdinal
                    }
                    entries += TimelineLayoutEntry.Media(
                        flatIndex = cursor,
                        key = MediaKey(row.volumeName, row.mediaStoreId),
                        mediaOrdinal = mediaOrdinal,
                        sortTimeMs = row.sortTimeMs,
                        localDate = localDate,
                        yearMonth = yearMonth,
                    )
                    monthMediaCounts[yearMonth] = (monthMediaCounts[yearMonth] ?: 0) + 1
                    cursor += 1
                    mediaOrdinal += 1
                }
            }

            val monthSections = monthOrder.map { month ->
                MonthSection(
                    yearMonth = month,
                    firstRowIndex = monthFirstRow.getValue(month),
                    firstMediaOrdinal = monthFirstOrdinal.getValue(month),
                    mediaCount = monthMediaCounts[month] ?: 0,
                )
            }
            return TimelineLayout(
                mode = mode,
                entries = entries,
                mediaCount = mediaOrdinal,
                monthSections = monthSections,
            )
        }
    }
}

/** Pure selection for the "On this day" row. */
fun onThisDayMemories(
    rows: List<TimelineSortRow>,
    today: LocalDate,
    zoneId: ZoneId,
): OnThisDayMemories {
    val items = mutableListOf<OnThisDayItem>()
    val years = sortedSetOf<Int>()
    for (row in rows) {
        val date = Instant.ofEpochMilli(row.sortTimeMs).atZone(zoneId).toLocalDate()
        if (date.month == today.month && date.dayOfMonth == today.dayOfMonth && date.year < today.year) {
            items += OnThisDayItem(
                key = MediaKey(row.volumeName, row.mediaStoreId),
                contentUri = row.contentUri,
                mediaType = row.mediaType,
                generationModified = row.generationModified,
                dateModifiedSec = row.dateModifiedSec,
                sortTimeMs = row.sortTimeMs,
                year = date.year,
                isFavorite = row.isFavorite,
                durationMs = row.durationMs,
            )
            years += date.year
        }
    }
    return OnThisDayMemories(items = items, years = years.toList().asReversed())
}
