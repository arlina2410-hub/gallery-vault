package com.example.gallerypoc.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Content-addressed blob; several local items may link to one blob. PRD §6.2. */
@Entity(tableName = "content_blobs")
data class ContentBlobEntity(
    @PrimaryKey @ColumnInfo(name = "sha256") val sha256: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "first_seen_at_ms") val firstSeenAtMs: Long,
)
