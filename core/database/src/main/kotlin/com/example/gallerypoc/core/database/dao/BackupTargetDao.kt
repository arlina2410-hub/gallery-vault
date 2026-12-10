package com.example.gallerypoc.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.gallerypoc.core.database.entity.BackupTargetEntity
import com.example.gallerypoc.core.model.TargetStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface BackupTargetDao {
    @Insert
    suspend fun insert(target: BackupTargetEntity): Long

    @Query("SELECT * FROM backup_targets WHERE target_id = :targetId")
    suspend fun find(targetId: String): BackupTargetEntity?

    @Query("UPDATE backup_targets SET is_active = :isActive, status = :status WHERE target_id = :targetId")
    suspend fun updateStatus(targetId: String, isActive: Boolean, status: TargetStatus): Int

    @Query("SELECT * FROM backup_targets WHERE is_active = 1 ORDER BY target_id")
    fun observeActive(): Flow<List<BackupTargetEntity>>
}
