package com.example.gallerypoc.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.gallerypoc.core.database.entity.SyncCheckpointEntity

@Dao
interface SyncCheckpointDao {
    @Upsert
    suspend fun upsert(checkpoint: SyncCheckpointEntity)

    @Query("SELECT value FROM sync_checkpoints WHERE `key` = :key")
    suspend fun value(key: String): String?

    @Query("DELETE FROM sync_checkpoints WHERE `key` = :key")
    suspend fun delete(key: String)
}
