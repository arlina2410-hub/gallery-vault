package com.example.gallerypoc.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.gallerypoc.core.database.entity.BackupRecordEntity
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.PauseReason
import kotlinx.coroutines.flow.Flow

/** One row of [observeCountsByState] for the dashboard (PRD §3). */
data class StateCount(
    @ColumnInfo(name = "state") val state: BackupState,
    @ColumnInfo(name = "count") val count: Long,
)

@Dao
interface BackupRecordDao {
    @Insert
    suspend fun insert(record: BackupRecordEntity): Long

    @Query("SELECT * FROM backup_records WHERE record_id = :recordId")
    suspend fun findById(recordId: Long): BackupRecordEntity?

    @Query("SELECT * FROM backup_records WHERE target_id = :targetId AND blob_sha256 = :blobSha256")
    suspend fun findByTargetAndBlob(targetId: String, blobSha256: String): BackupRecordEntity?

    @Query("SELECT * FROM backup_records WHERE target_id = :targetId")
    suspend fun listByTarget(targetId: String): List<BackupRecordEntity>

    @Query("SELECT * FROM backup_records WHERE state = :state ORDER BY record_id")
    suspend fun listByState(state: BackupState): List<BackupRecordEntity>

    @Query("SELECT * FROM backup_records ORDER BY updated_at_ms DESC")
    suspend fun listAll(): List<BackupRecordEntity>

    /** Records the engine may start now; due retries are included once their time has come. */
    @Query(
        "SELECT * FROM backup_records WHERE state = 'QUEUED' " +
            "OR (state IN ('RATE_LIMITED', 'FAILED_RETRYABLE') " +
            "AND next_retry_at_ms IS NOT NULL AND next_retry_at_ms <= :now) " +
            "ORDER BY record_id",
    )
    suspend fun listDue(now: Long): List<BackupRecordEntity>

    /** Harness queue: every record with its live state, newest first. */
    @Query("SELECT * FROM backup_records ORDER BY updated_at_ms DESC")
    fun observeQueue(): Flow<List<BackupRecordEntity>>

    @Query("SELECT state, COUNT(*) AS count FROM backup_records GROUP BY state")
    fun observeCountsByState(): Flow<List<StateCount>>

    @Query("UPDATE backup_records SET state = :state, updated_at_ms = :now WHERE record_id = :recordId")
    suspend fun updateState(recordId: Long, state: BackupState, now: Long)

    @Query(
        "UPDATE backup_records SET state = :state, client_tx_id = :clientTxId, updated_at_ms = :now " +
            "WHERE record_id = :recordId",
    )
    suspend fun beginUpload(recordId: Long, state: BackupState, clientTxId: String, now: Long)

    @Query(
        "UPDATE backup_records SET state = :state, client_tx_id = NULL, updated_at_ms = :now " +
            "WHERE record_id = :recordId",
    )
    suspend fun requeue(recordId: Long, state: BackupState, now: Long)

    @Query(
        "UPDATE backup_records SET state = :state, next_retry_at_ms = NULL, updated_at_ms = :now " +
            "WHERE record_id = :recordId",
    )
    suspend fun clearRetry(recordId: Long, state: BackupState, now: Long)

    @Query(
        "UPDATE backup_records SET state = :state, pause_reason = :pauseReason, retry_count = :retryCount, " +
            "next_retry_at_ms = :nextRetryAtMs, updated_at_ms = :now WHERE record_id = :recordId",
    )
    suspend fun applyFailure(
        recordId: Long,
        state: BackupState,
        pauseReason: PauseReason?,
        retryCount: Int,
        nextRetryAtMs: Long?,
        now: Long,
    )

    @Query(
        "UPDATE backup_records SET state = :state, remote_message_id = :messageId, " +
            "remote_file_unique_id = :fileUniqueId, remote_thumb_unique_id = :thumbUniqueId, " +
            "remote_acknowledged_at_ms = :acknowledgedAtMs, updated_at_ms = :now WHERE record_id = :recordId",
    )
    suspend fun applyRemoteRef(
        recordId: Long,
        state: BackupState,
        messageId: Long,
        fileUniqueId: String?,
        thumbUniqueId: String?,
        acknowledgedAtMs: Long,
        now: Long,
    )

    @Query("DELETE FROM backup_records WHERE record_id = :recordId")
    suspend fun delete(recordId: Long)
}
