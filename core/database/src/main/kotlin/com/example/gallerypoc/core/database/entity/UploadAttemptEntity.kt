package com.example.gallerypoc.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.gallerypoc.core.model.AttemptOutcome

/** Immutable audit and crash-recovery log of one upload attempt. PRD §6.5. */
@Entity(
    tableName = "upload_attempts",
    foreignKeys = [
        ForeignKey(
            entity = BackupRecordEntity::class,
            parentColumns = ["record_id"],
            childColumns = ["record_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["record_id"]),
        Index(value = ["client_tx_id"], unique = true),
    ],
)
data class UploadAttemptEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "attempt_id") val attemptId: Long = 0,
    @ColumnInfo(name = "record_id") val recordId: Long,
    @ColumnInfo(name = "attempt_no") val attemptNo: Int,
    @ColumnInfo(name = "client_tx_id") val clientTxId: String,
    @ColumnInfo(name = "td_pending_message_id") val tdPendingMessageId: Long? = null,
    @ColumnInfo(name = "staged_file_path") val stagedFilePath: String? = null,
    @ColumnInfo(name = "staged_sha256") val stagedSha256: String,
    @ColumnInfo(name = "staged_bytes") val stagedBytes: Long,
    @ColumnInfo(name = "started_at_ms") val startedAtMs: Long,
    @ColumnInfo(name = "completed_at_ms") val completedAtMs: Long? = null,
    @ColumnInfo(name = "outcome") val outcome: AttemptOutcome = AttemptOutcome.IN_FLIGHT,
)
