package com.example.gallerypoc.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus

/** One MediaStore item. PRD §6.1. */
@Entity(
    tableName = "local_media",
    primaryKeys = ["volume_name", "media_store_id"],
    foreignKeys = [
        ForeignKey(
            entity = ContentBlobEntity::class,
            parentColumns = ["sha256"],
            childColumns = ["blob_sha256"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["blob_sha256"]),
        Index(value = ["bucket_id", "sort_time_ms"]),
        Index(value = ["generation_modified"]),
        Index(value = ["hash_status", "backup_intent"]),
        Index(value = ["sort_time_ms", "media_store_id"]),
        Index(value = ["date_added_sec", "media_store_id"]),
    ],
)
data class LocalMediaEntity(
    @ColumnInfo(name = "volume_name") val volumeName: String,
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long,
    @ColumnInfo(name = "content_uri") val contentUri: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "media_type") val mediaType: MediaType,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "date_taken_ms") val dateTakenMs: Long? = null,
    @ColumnInfo(name = "date_modified_sec") val dateModifiedSec: Long,
    @ColumnInfo(name = "date_added_sec", defaultValue = "0") val dateAddedSec: Long = 0L,
    @ColumnInfo(name = "generation_modified") val generationModified: Long,
    @ColumnInfo(name = "sort_time_ms") val sortTimeMs: Long,
    @ColumnInfo(name = "width", defaultValue = "0") val width: Int = 0,
    @ColumnInfo(name = "height", defaultValue = "0") val height: Int = 0,
    @ColumnInfo(name = "duration_ms") val durationMs: Long? = null,
    @ColumnInfo(name = "bucket_id") val bucketId: String,
    @ColumnInfo(name = "bucket_name") val bucketName: String,
    @ColumnInfo(name = "is_favorite", defaultValue = "0") val isFavorite: Boolean = false,
    @ColumnInfo(name = "blob_sha256") val blobSha256: String? = null,
    @ColumnInfo(name = "hash_status") val hashStatus: HashStatus,
    @ColumnInfo(name = "fingerprint") val fingerprint: String,
    @ColumnInfo(name = "backup_intent") val backupIntent: BackupIntent,
    @ColumnInfo(name = "source_status") val sourceStatus: SourceStatus,
)
