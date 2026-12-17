package com.example.gallerypoc.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.MediaType
import kotlinx.coroutines.flow.Flow

/** Lightweight ordering row used to build exact timeline headers, scroll anchors and thumbnails. */
data class TimelineSortRow(
    @ColumnInfo(name = "volume_name") val volumeName: String,
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long,
    @ColumnInfo(name = "sort_time_ms") val sortTimeMs: Long,
    @ColumnInfo(name = "content_uri") val contentUri: String,
    @ColumnInfo(name = "media_type") val mediaType: MediaType,
    @ColumnInfo(name = "generation_modified") val generationModified: Long,
    @ColumnInfo(name = "date_modified_sec") val dateModifiedSec: Long,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean = false,
    @ColumnInfo(name = "duration_ms") val durationMs: Long? = null,
)

/**
 * Read-only queries for the Phase 1 timeline.
 *
 * Visibility follows PRD §6.1/G3: `MISSING` and `NOT_VISIBLE` rows never appear in the grid.
 * Ordering is the P4 contract: `sort_time_ms DESC, media_store_id DESC`, with the volume as a
 * deterministic tie-breaker for the rare duplicate MediaStore ID across volumes. The caller
 * supplies a non-empty [hiddenBucketIds] list (a single sentinel when nothing is hidden) because
 * SQLite's `NOT IN ()` is invalid.
 */
@Dao
interface TimelineDao {
    @Query(
        "SELECT * FROM local_media " +
            "WHERE source_status IN ('PRESENT', 'MODIFIED') " +
            "AND bucket_id NOT IN (:hiddenBucketIds) " +
            "AND (:filter = 'ALL' " +
            "OR (:filter = 'CAMERA' AND lower(bucket_name) = 'camera') " +
            "OR (:filter = 'VIDEOS' AND media_type = 'VIDEO') " +
            "OR (:filter = 'FAVORITES' AND is_favorite = 1) " +
            "OR (:filter = 'SCREENSHOTS' AND lower(bucket_name) = 'screenshots') " +
            "OR (:filter = 'DOWNLOADS' AND lower(bucket_name) IN ('download', 'downloads'))) " +
            "ORDER BY sort_time_ms DESC, media_store_id DESC, volume_name DESC " +
            "LIMIT :limit OFFSET :offset",
    )
    suspend fun page(
        filter: String,
        hiddenBucketIds: List<String>,
        limit: Int,
        offset: Int,
    ): List<LocalMediaEntity>

    /**
     * Ordering keys for the complete filtered timeline, in the same order as [page]. The layout
     * groups these in local time and derives every header position from the counts, so no
     * `insertSeparators` pass can shift paging, placeholders, scrollbar size or jumps.
     */
    @Query(
        "SELECT volume_name, media_store_id, sort_time_ms, content_uri, media_type, " +
            "generation_modified, date_modified_sec, is_favorite, duration_ms FROM local_media " +
            "WHERE source_status IN ('PRESENT', 'MODIFIED') " +
            "AND bucket_id NOT IN (:hiddenBucketIds) " +
            "AND (:filter = 'ALL' " +
            "OR (:filter = 'CAMERA' AND lower(bucket_name) = 'camera') " +
            "OR (:filter = 'VIDEOS' AND media_type = 'VIDEO') " +
            "OR (:filter = 'FAVORITES' AND is_favorite = 1) " +
            "OR (:filter = 'SCREENSHOTS' AND lower(bucket_name) = 'screenshots') " +
            "OR (:filter = 'DOWNLOADS' AND lower(bucket_name) IN ('download', 'downloads'))) " +
            "ORDER BY sort_time_ms DESC, media_store_id DESC, volume_name DESC",
    )
    suspend fun timelineRows(filter: String, hiddenBucketIds: List<String>): List<TimelineSortRow>

    /** Same ordering as [timelineRows], re-emitted whenever `local_media` changes. */
    @Query(
        "SELECT volume_name, media_store_id, sort_time_ms, content_uri, media_type, " +
            "generation_modified, date_modified_sec, is_favorite, duration_ms FROM local_media " +
            "WHERE source_status IN ('PRESENT', 'MODIFIED') " +
            "AND bucket_id NOT IN (:hiddenBucketIds) " +
            "AND (:filter = 'ALL' " +
            "OR (:filter = 'CAMERA' AND lower(bucket_name) = 'camera') " +
            "OR (:filter = 'VIDEOS' AND media_type = 'VIDEO') " +
            "OR (:filter = 'FAVORITES' AND is_favorite = 1) " +
            "OR (:filter = 'SCREENSHOTS' AND lower(bucket_name) = 'screenshots') " +
            "OR (:filter = 'DOWNLOADS' AND lower(bucket_name) IN ('download', 'downloads'))) " +
            "ORDER BY sort_time_ms DESC, media_store_id DESC, volume_name DESC",
    )
    fun observeTimelineRows(filter: String, hiddenBucketIds: List<String>): Flow<List<TimelineSortRow>>

    /**
     * Same visibility, filter and ordering contract as [page] for the P5 viewer pager.
     * Changes to the library re-emit the list; callers keep their current item keyed by ID.
     */
    @Query(
        "SELECT * FROM local_media " +
            "WHERE source_status IN ('PRESENT', 'MODIFIED') " +
            "AND bucket_id NOT IN (:hiddenBucketIds) " +
            "AND (:filter = 'ALL' " +
            "OR (:filter = 'CAMERA' AND lower(bucket_name) = 'camera') " +
            "OR (:filter = 'VIDEOS' AND media_type = 'VIDEO') " +
            "OR (:filter = 'FAVORITES' AND is_favorite = 1) " +
            "OR (:filter = 'SCREENSHOTS' AND lower(bucket_name) = 'screenshots') " +
            "OR (:filter = 'DOWNLOADS' AND lower(bucket_name) IN ('download', 'downloads'))) " +
            "ORDER BY sort_time_ms DESC, media_store_id DESC, volume_name DESC",
    )
    fun observeFilteredMedia(
        filter: String,
        hiddenBucketIds: List<String>,
    ): Flow<List<LocalMediaEntity>>
}
