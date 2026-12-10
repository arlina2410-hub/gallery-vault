package com.example.gallerypoc.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.gallerypoc.core.model.ConflictPolicy
import com.example.gallerypoc.core.model.RestoreState

/** One restore job. PRD §6.6. */
@Entity(
    tableName = "restore_jobs",
    foreignKeys = [
        ForeignKey(
            entity = BackupRecordEntity::class,
            parentColumns = ["record_id"],
            childColumns = ["record_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["record_id"])],
)
data class RestoreJobEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "restore_id") val restoreId: Long = 0,
    @ColumnInfo(name = "record_id") val recordId: Long,
    @ColumnInfo(name = "target_display_name") val targetDisplayName: String,
    @ColumnInfo(name = "target_relative_path") val targetRelativePath: String,
    @ColumnInfo(name = "final_display_name") val finalDisplayName: String? = null,
    @ColumnInfo(name = "conflict_policy") val conflictPolicy: ConflictPolicy = ConflictPolicy.AUTO_RENAME,
    @ColumnInfo(name = "state") val state: RestoreState = RestoreState.PENDING,
    @ColumnInfo(name = "bytes_downloaded") val bytesDownloaded: Long = 0,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long,
    @ColumnInfo(name = "staging_path") val stagingPath: String? = null,
    @ColumnInfo(name = "restored_content_uri") val restoredContentUri: String? = null,
    @ColumnInfo(name = "error_message") val errorMessage: String? = null,
    @ColumnInfo(name = "created_at_ms") val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long,
)
