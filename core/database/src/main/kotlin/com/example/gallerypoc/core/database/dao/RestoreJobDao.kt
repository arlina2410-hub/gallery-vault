package com.example.gallerypoc.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.example.gallerypoc.core.database.entity.RestoreJobEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RestoreJobDao {
    @Insert
    suspend fun insert(job: RestoreJobEntity): Long

    @Update
    suspend fun update(job: RestoreJobEntity)

    @Query("SELECT * FROM restore_jobs WHERE restore_id = :restoreId")
    suspend fun find(restoreId: Long): RestoreJobEntity?

    @Query("SELECT * FROM restore_jobs ORDER BY created_at_ms ASC")
    fun observeAll(): Flow<List<RestoreJobEntity>>

    @Query(
        "UPDATE restore_jobs SET bytes_downloaded = :bytesDownloaded, updated_at_ms = :now " +
            "WHERE restore_id = :restoreId",
    )
    suspend fun updateProgress(restoreId: Long, bytesDownloaded: Long, now: Long)
}
