package com.example.gallerypoc.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalMediaDao {
    @Upsert
    suspend fun upsert(media: LocalMediaEntity)

    @Query("SELECT * FROM local_media WHERE volume_name = :volumeName AND media_store_id = :mediaStoreId")
    suspend fun find(volumeName: String, mediaStoreId: Long): LocalMediaEntity?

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

    @Query("SELECT COUNT(*) FROM local_media")
    suspend fun count(): Long
}
