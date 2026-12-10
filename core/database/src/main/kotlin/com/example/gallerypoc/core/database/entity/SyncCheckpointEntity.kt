package com.example.gallerypoc.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Resumable scan/index cursors. Keys are defined in [com.example.gallerypoc.core.database.SyncCheckpointKeys]. PRD §6.7. */
@Entity(tableName = "sync_checkpoints")
data class SyncCheckpointEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "value") val value: String,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long,
)
