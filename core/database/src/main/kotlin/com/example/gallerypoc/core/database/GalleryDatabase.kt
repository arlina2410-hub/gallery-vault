package com.example.gallerypoc.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.gallerypoc.core.database.dao.BackupRecordDao
import com.example.gallerypoc.core.database.dao.BackupTargetDao
import com.example.gallerypoc.core.database.dao.ContentBlobDao
import com.example.gallerypoc.core.database.dao.LocalMediaDao
import com.example.gallerypoc.core.database.dao.RestoreJobDao
import com.example.gallerypoc.core.database.dao.SyncCheckpointDao
import com.example.gallerypoc.core.database.dao.UploadAttemptDao
import com.example.gallerypoc.core.database.entity.BackupRecordEntity
import com.example.gallerypoc.core.database.entity.BackupTargetEntity
import com.example.gallerypoc.core.database.entity.ContentBlobEntity
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.database.entity.RestoreJobEntity
import com.example.gallerypoc.core.database.entity.SyncCheckpointEntity
import com.example.gallerypoc.core.database.entity.UploadAttemptEntity

/**
 * The seven tables of PRD §6. Record state changes MUST go through [BackupTransactions], which
 * applies the `:core:model` reducer.
 */
@Database(
    entities = [
        LocalMediaEntity::class,
        ContentBlobEntity::class,
        BackupTargetEntity::class,
        BackupRecordEntity::class,
        UploadAttemptEntity::class,
        RestoreJobEntity::class,
        SyncCheckpointEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class GalleryDatabase : RoomDatabase() {
    abstract fun localMediaDao(): LocalMediaDao

    abstract fun contentBlobDao(): ContentBlobDao

    abstract fun backupTargetDao(): BackupTargetDao

    abstract fun backupRecordDao(): BackupRecordDao

    abstract fun uploadAttemptDao(): UploadAttemptDao

    abstract fun restoreJobDao(): RestoreJobDao

    abstract fun syncCheckpointDao(): SyncCheckpointDao

    companion object {
        const val FILE_NAME = "gallery-vault.db"

        fun open(context: Context): GalleryDatabase =
            Room.databaseBuilder(context, GalleryDatabase::class.java, FILE_NAME)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
