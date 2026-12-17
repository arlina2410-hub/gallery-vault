package com.example.gallerypoc.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.gallerypoc.core.database.dao.BackupRecordDao
import com.example.gallerypoc.core.database.dao.BackupTargetDao
import com.example.gallerypoc.core.database.dao.ContentBlobDao
import com.example.gallerypoc.core.database.dao.LocalMediaDao
import com.example.gallerypoc.core.database.dao.RestoreJobDao
import com.example.gallerypoc.core.database.dao.SyncCheckpointDao
import com.example.gallerypoc.core.database.dao.TimelineDao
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
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class GalleryDatabase : RoomDatabase() {
    abstract fun localMediaDao(): LocalMediaDao

    abstract fun timelineDao(): TimelineDao

    abstract fun contentBlobDao(): ContentBlobDao

    abstract fun backupTargetDao(): BackupTargetDao

    abstract fun backupRecordDao(): BackupRecordDao

    abstract fun uploadAttemptDao(): UploadAttemptDao

    abstract fun restoreJobDao(): RestoreJobDao

    abstract fun syncCheckpointDao(): SyncCheckpointDao

    companion object {
        const val FILE_NAME = "gallery-vault.db"

        /**
         * Additive v1 -> v2: the timeline's `sort_time_ms DESC, media_store_id DESC` order.
         * Existing rows, favorites and backup columns are untouched.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_local_media_sort_time_ms_media_store_id` " +
                        "ON `local_media` (`sort_time_ms`, `media_store_id`)",
                )
            }
        }

        fun open(context: Context): GalleryDatabase =
            Room.databaseBuilder(context, GalleryDatabase::class.java, FILE_NAME)
                .addMigrations(MIGRATION_1_2)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
