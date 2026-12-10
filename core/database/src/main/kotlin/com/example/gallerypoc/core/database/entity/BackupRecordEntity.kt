package com.example.gallerypoc.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.PauseReason

/** Authoritative backup state per (target, blob). PRD §6.4. */
@Entity(
    tableName = "backup_records",
    foreignKeys = [
        ForeignKey(
            entity = BackupTargetEntity::class,
            parentColumns = ["target_id"],
            childColumns = ["target_id"],
        ),
        ForeignKey(
            entity = ContentBlobEntity::class,
            parentColumns = ["sha256"],
            childColumns = ["blob_sha256"],
        ),
    ],
    indices = [
        Index(value = ["target_id", "blob_sha256"], unique = true),
        // SQLite treats every NULL as distinct, so multiple records may have no remote id.
        Index(value = ["target_id", "remote_message_id"], unique = true),
        Index(value = ["blob_sha256"]),
    ],
)
data class BackupRecordEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "record_id") val recordId: Long = 0,
    @ColumnInfo(name = "target_id") val targetId: String,
    @ColumnInfo(name = "blob_sha256") val blobSha256: String,
    @ColumnInfo(name = "state") val state: BackupState = BackupState.QUEUED,
    @ColumnInfo(name = "pause_reason") val pauseReason: PauseReason? = null,
    @ColumnInfo(name = "client_tx_id") val clientTxId: String? = null,
    @ColumnInfo(name = "remote_message_id") val remoteMessageId: Long? = null,
    @ColumnInfo(name = "remote_file_unique_id") val remoteFileUniqueId: String? = null,
    @ColumnInfo(name = "remote_thumb_unique_id") val remoteThumbUniqueId: String? = null,
    @ColumnInfo(name = "remote_acknowledged_at_ms") val remoteAcknowledgedAtMs: Long? = null,
    @ColumnInfo(name = "verified_at_ms") val verifiedAtMs: Long? = null,
    @ColumnInfo(name = "last_error_code") val lastErrorCode: Int? = null,
    @ColumnInfo(name = "last_error_message") val lastErrorMessage: String? = null,
    @ColumnInfo(name = "retry_count", defaultValue = "0") val retryCount: Int = 0,
    @ColumnInfo(name = "next_retry_at_ms") val nextRetryAtMs: Long? = null,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long,
)
