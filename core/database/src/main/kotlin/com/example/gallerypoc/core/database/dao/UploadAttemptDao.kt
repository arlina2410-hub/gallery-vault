package com.example.gallerypoc.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.gallerypoc.core.database.entity.UploadAttemptEntity
import com.example.gallerypoc.core.model.AttemptOutcome

@Dao
interface UploadAttemptDao {
    @Insert
    suspend fun insert(attempt: UploadAttemptEntity): Long

    @Query("SELECT * FROM upload_attempts WHERE client_tx_id = :clientTxId")
    suspend fun findByTx(clientTxId: String): UploadAttemptEntity?

    @Query("SELECT * FROM upload_attempts WHERE record_id = :recordId ORDER BY attempt_no DESC LIMIT 1")
    suspend fun latestForRecord(recordId: Long): UploadAttemptEntity?

    @Query("SELECT * FROM upload_attempts WHERE record_id = :recordId ORDER BY attempt_no ASC")
    suspend fun listForRecord(recordId: Long): List<UploadAttemptEntity>

    /** All attempts a crash could have left mid-send (PRD §8.6). */
    @Query("SELECT * FROM upload_attempts WHERE outcome = 'IN_FLIGHT'")
    suspend fun listInFlight(): List<UploadAttemptEntity>

    /** Idempotent: only an IN_FLIGHT attempt is completed; returns affected rows. */
    @Query(
        "UPDATE upload_attempts SET outcome = :outcome, completed_at_ms = :completedAtMs " +
            "WHERE client_tx_id = :clientTxId AND outcome = 'IN_FLIGHT'",
    )
    suspend fun complete(clientTxId: String, outcome: AttemptOutcome, completedAtMs: Long): Int

    @Query("SELECT COUNT(*) FROM upload_attempts")
    suspend fun count(): Long
}
