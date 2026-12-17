package com.example.gallerypoc.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import kotlinx.coroutines.flow.Flow

/** One album, grouped strictly by `bucket_id` (two folders may share a display name). */
data class AlbumSummaryRow(
    @ColumnInfo(name = "bucket_id") val bucketId: String,
    @ColumnInfo(name = "bucket_name") val bucketName: String,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "latest_sort_time_ms") val latestSortTimeMs: Long,
    @ColumnInfo(name = "cover_volume_name") val coverVolumeName: String?,
    @ColumnInfo(name = "cover_media_store_id") val coverMediaStoreId: Long?,
    @ColumnInfo(name = "cover_content_uri") val coverContentUri: String?,
    @ColumnInfo(name = "cover_generation_modified") val coverGenerationModified: Long?,
    @ColumnInfo(name = "cover_date_modified_sec") val coverDateModifiedSec: Long?,
)

/** Minimal ordering key used by cross-page selection ranges and select-all. */
data class MediaKeyRow(
    @ColumnInfo(name = "volume_name") val volumeName: String,
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long,
)

/**
 * P6 read-only queries: albums grouped by bucket, search with escaped LIKE and natural-date
 * bounds, and ordered keys for selection ranges across unloaded pages. Only visible rows
 * (`PRESENT`/`MODIFIED`) are returned, matching [TimelineDao].
 */
@Dao
interface GalleryDao {
    @Query(
        "SELECT l.bucket_id AS bucket_id, " +
            "MIN(l.bucket_name) AS bucket_name, " +
            "COUNT(*) AS item_count, " +
            "MAX(l.sort_time_ms) AS latest_sort_time_ms, " +
            "(SELECT c.volume_name FROM local_media c " +
            "  WHERE c.bucket_id = l.bucket_id AND c.source_status IN ('PRESENT', 'MODIFIED') " +
            "  ORDER BY c.sort_time_ms DESC, c.media_store_id DESC, c.volume_name DESC LIMIT 1) " +
            "  AS cover_volume_name, " +
            "(SELECT c.media_store_id FROM local_media c " +
            "  WHERE c.bucket_id = l.bucket_id AND c.source_status IN ('PRESENT', 'MODIFIED') " +
            "  ORDER BY c.sort_time_ms DESC, c.media_store_id DESC, c.volume_name DESC LIMIT 1) " +
            "  AS cover_media_store_id, " +
            "(SELECT c.content_uri FROM local_media c " +
            "  WHERE c.bucket_id = l.bucket_id AND c.source_status IN ('PRESENT', 'MODIFIED') " +
            "  ORDER BY c.sort_time_ms DESC, c.media_store_id DESC, c.volume_name DESC LIMIT 1) " +
            "  AS cover_content_uri, " +
            "(SELECT c.generation_modified FROM local_media c " +
            "  WHERE c.bucket_id = l.bucket_id AND c.source_status IN ('PRESENT', 'MODIFIED') " +
            "  ORDER BY c.sort_time_ms DESC, c.media_store_id DESC, c.volume_name DESC LIMIT 1) " +
            "  AS cover_generation_modified, " +
            "(SELECT c.date_modified_sec FROM local_media c " +
            "  WHERE c.bucket_id = l.bucket_id AND c.source_status IN ('PRESENT', 'MODIFIED') " +
            "  ORDER BY c.sort_time_ms DESC, c.media_store_id DESC, c.volume_name DESC LIMIT 1) " +
            "  AS cover_date_modified_sec " +
            "FROM local_media l " +
            "WHERE l.source_status IN ('PRESENT', 'MODIFIED') " +
            "GROUP BY l.bucket_id " +
            "ORDER BY latest_sort_time_ms DESC, l.bucket_id ASC",
    )
    fun observeAlbums(): Flow<List<AlbumSummaryRow>>

    @Query(
        "SELECT * FROM local_media " +
            "WHERE bucket_id = :bucketId AND source_status IN ('PRESENT', 'MODIFIED') " +
            "ORDER BY sort_time_ms DESC, media_store_id DESC, volume_name DESC",
    )
    fun observeAlbumMedia(bucketId: String): Flow<List<LocalMediaEntity>>

    /**
     * Search by filename or album display name (caller escapes LIKE wildcards and supplies
     * `%...%`), optionally bounded to a capture-date window. `sort` is `DATE_TAKEN`,
     * `DATE_ADDED`, `NAME` or `SIZE`.
     */
    @Query(
        "SELECT * FROM local_media " +
            "WHERE source_status IN ('PRESENT', 'MODIFIED') " +
            "AND (display_name LIKE :pattern ESCAPE '\\' OR bucket_name LIKE :pattern ESCAPE '\\') " +
            "AND (:dateFromMs IS NULL OR sort_time_ms >= :dateFromMs) " +
            "AND (:dateToMsExclusive IS NULL OR sort_time_ms < :dateToMsExclusive) " +
            "ORDER BY " +
            "CASE WHEN :sort = 'DATE_ADDED' THEN date_added_sec END DESC, " +
            "CASE WHEN :sort = 'DATE_TAKEN' THEN sort_time_ms END DESC, " +
            "CASE WHEN :sort = 'NAME' THEN lower(display_name) END ASC, " +
            "CASE WHEN :sort = 'SIZE' THEN size_bytes END DESC, " +
            "media_store_id DESC, volume_name DESC",
    )
    fun observeSearchResults(
        pattern: String,
        dateFromMs: Long?,
        dateToMsExclusive: Long?,
        sort: String,
    ): Flow<List<LocalMediaEntity>>

    /**
     * Complete ordered key list for the current timeline filter and hidden buckets. Selection
     * range resolution uses this query so ranges work across unloaded Paging pages.
     */
    @Query(
        "SELECT volume_name, media_store_id FROM local_media " +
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
    suspend fun orderedMediaKeys(filter: String, hiddenBucketIds: List<String>): List<MediaKeyRow>

    @Query(
        "SELECT * FROM local_media " +
            "WHERE volume_name = :volumeName AND media_store_id IN (:mediaStoreIds)",
    )
    suspend fun mediaByVolumeAndIds(
        volumeName: String,
        mediaStoreIds: List<Long>,
    ): List<LocalMediaEntity>

    @Query(
        "SELECT * FROM local_media WHERE volume_name = :volumeName AND media_store_id = :mediaStoreId",
    )
    suspend fun findMedia(volumeName: String, mediaStoreId: Long): LocalMediaEntity?
}
