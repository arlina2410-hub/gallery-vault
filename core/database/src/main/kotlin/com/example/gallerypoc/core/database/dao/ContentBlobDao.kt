package com.example.gallerypoc.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.gallerypoc.core.database.entity.ContentBlobEntity

@Dao
interface ContentBlobDao {
    /** Blob identity is its SHA-256; an existing row is never rewritten. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(blob: ContentBlobEntity): Long

    @Query("SELECT * FROM content_blobs WHERE sha256 = :sha256")
    suspend fun find(sha256: String): ContentBlobEntity?

    @Query("SELECT COUNT(*) FROM content_blobs")
    suspend fun count(): Long
}
