package com.example.gallerypoc.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.flow.Flow

data class LocalMediaIdStatus(
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long,
    @ColumnInfo(name = "source_status") val sourceStatus: SourceStatus,
)

@Dao
interface LocalMediaDao {
    @Upsert
    suspend fun upsert(media: LocalMediaEntity)

    /** Strict insert used by the MediaStore index; app/backup columns come from [LocalMediaEntity] defaults. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(media: LocalMediaEntity)

    /** Debug-only synthetic seeding; the caller clears the synthetic volume before inserting. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(media: List<LocalMediaEntity>)

    /** Debug-only synthetic cleanup; callers must restrict this to the synthetic volume. */
    @Query("DELETE FROM local_media WHERE volume_name = :volumeName")
    suspend fun deleteByVolume(volumeName: String): Int

    @Query("SELECT COUNT(*) FROM local_media WHERE volume_name = :volumeName")
    suspend fun countByVolume(volumeName: String): Long

    @Query("SELECT * FROM local_media WHERE volume_name = :volumeName AND media_store_id = :mediaStoreId")
    suspend fun find(volumeName: String, mediaStoreId: Long): LocalMediaEntity?

    @Query("SELECT media_store_id, source_status FROM local_media WHERE volume_name = :volumeName")
    suspend fun idStatuses(volumeName: String): List<LocalMediaIdStatus>

    /**
     * Updates only MediaStore-owned columns. `is_favorite`, `blob_sha256`, `hash_status` and
     * `backup_intent` are never touched. A changed fingerprint marks the row `MODIFIED`; an
     * existing `MODIFIED` row stays `MODIFIED`; otherwise a visible row becomes `PRESENT`.
     */
    @Query(
        "UPDATE local_media SET " +
            "content_uri = :contentUri, relative_path = :relativePath, " +
            "display_name = :displayName, mime_type = :mimeType, media_type = :mediaType, " +
            "size_bytes = :sizeBytes, date_taken_ms = :dateTakenMs, " +
            "date_modified_sec = :dateModifiedSec, date_added_sec = :dateAddedSec, " +
            "generation_modified = :generationModified, " +
            "sort_time_ms = :sortTimeMs, width = :width, height = :height, " +
            "duration_ms = :durationMs, bucket_id = :bucketId, bucket_name = :bucketName, " +
            "source_status = CASE " +
            "WHEN fingerprint != :fingerprint THEN 'MODIFIED' " +
            "WHEN source_status = 'MODIFIED' THEN 'MODIFIED' " +
            "ELSE 'PRESENT' END, " +
            "fingerprint = :fingerprint " +
            "WHERE volume_name = :volumeName AND media_store_id = :mediaStoreId",
    )
    @Suppress("LongParameterList")
    suspend fun updateMediaStoreFields(
        volumeName: String,
        mediaStoreId: Long,
        contentUri: String,
        relativePath: String,
        displayName: String,
        mimeType: String,
        mediaType: MediaType,
        sizeBytes: Long,
        dateTakenMs: Long?,
        dateModifiedSec: Long,
        dateAddedSec: Long = 0L,
        generationModified: Long,
        sortTimeMs: Long,
        width: Int,
        height: Int,
        durationMs: Long?,
        bucketId: String,
        bucketName: String,
        fingerprint: String,
    ): Int

    /** Upload-staging resolver: any present local item carrying this blob. */
    @Query("SELECT * FROM local_media WHERE blob_sha256 = :blobSha256 AND source_status = 'PRESENT' LIMIT 1")
    suspend fun findFirstByBlob(blobSha256: String): LocalMediaEntity?

    @Query("SELECT * FROM local_media ORDER BY sort_time_ms DESC")
    fun observeAll(): Flow<List<LocalMediaEntity>>

    @Query(
        "UPDATE local_media SET source_status = :status " +
            "WHERE volume_name = :volumeName AND media_store_id = :mediaStoreId",
    )
    suspend fun updateSourceStatus(volumeName: String, mediaStoreId: Long, status: SourceStatus): Int

    @Query(
        "UPDATE local_media SET source_status = 'MODIFIED', hash_status = 'PENDING' " +
            "WHERE volume_name = :volumeName AND media_store_id = :mediaStoreId",
    )
    suspend fun markModifiedForRehash(volumeName: String, mediaStoreId: Long): Int

    /** Partial-access mode: invisible items never become MISSING and never touch backup records (G3). */
    @Query(
        "UPDATE local_media SET source_status = 'NOT_VISIBLE' " +
            "WHERE volume_name = :volumeName AND media_store_id IN (:mediaStoreIds)",
    )
    suspend fun markNotVisible(volumeName: String, mediaStoreIds: List<Long>): Int

    @Query(
        "UPDATE local_media SET source_status = 'MISSING' " +
            "WHERE volume_name = :volumeName AND media_store_id IN (:mediaStoreIds)",
    )
    suspend fun markMissing(volumeName: String, mediaStoreIds: List<Long>): Int

    @Query(
        "UPDATE local_media SET source_status = 'NOT_VISIBLE' " +
            "WHERE volume_name = :volumeName AND source_status != 'NOT_VISIBLE'",
    )
    suspend fun markAllNotVisible(volumeName: String): Int

    @Query("SELECT COUNT(*) FROM local_media")
    suspend fun count(): Long

    /** Room-only favorite flag; never touches MediaStore or backup-owned columns. */
    @Query(
        "UPDATE local_media SET is_favorite = :favorite " +
            "WHERE volume_name = :volumeName AND media_store_id = :mediaStoreId",
    )
    suspend fun setFavorite(volumeName: String, mediaStoreId: Long, favorite: Boolean): Int

    /** P6 batch favorite update; callers chunk ids to stay below SQLite's bind limit. */
    @Query(
        "UPDATE local_media SET is_favorite = :favorite " +
            "WHERE volume_name = :volumeName AND media_store_id IN (:mediaStoreIds)",
    )
    suspend fun setFavorites(volumeName: String, mediaStoreIds: List<Long>, favorite: Boolean): Int
}
