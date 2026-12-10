package com.example.gallerypoc.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.gallerypoc.core.database.entity.RestoreJobEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RestoreJobDao {
    @Insert
    suspend fun insert(job: RestoreJobEntity): Long

    @Query("SELECT * FROM restore_jobs WHERE restore_id = :restoreId")
    suspend fun find(restoreId: Long): RestoreJobEntity?

    @Query("SELECT * FROM restore_jobs ORDER BY created_at_ms ASC")
    fun observeAll(): Flow<List<RestoreJobEntity>>
}
