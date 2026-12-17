package com.example.gallerypoc.core.database

import androidx.room.withTransaction
import com.example.gallerypoc.core.database.dao.LocalMediaDao
import com.example.gallerypoc.core.database.dao.LocalMediaIdStatus
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.database.entity.SyncCheckpointEntity
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.SourceStatus

/**
 * Room write coordinator for the Phase 1 local media index. `local_media` rows are only inserted
 * or updated through MediaStore-owned columns; app/backup-owned columns are never overwritten,
 * and rows are never deleted (PRD §6.1, §10.2).
 */
class MediaIndexTransactions(
    private val database: GalleryDatabase,
    private val clock: Clock,
) {
    private val localMedia: LocalMediaDao = database.localMediaDao()
    private val checkpoints = database.syncCheckpointDao()

    suspend fun upsertBatch(items: List<LocalMediaEntity>) {
        if (items.isEmpty()) return
        database.withTransaction {
            for (item in items) {
                val existing = localMedia.find(item.volumeName, item.mediaStoreId)
                if (existing == null) {
                    localMedia.insert(item)
                } else {
                    localMedia.updateMediaStoreFields(
                        volumeName = item.volumeName,
                        mediaStoreId = item.mediaStoreId,
                        contentUri = item.contentUri,
                        relativePath = item.relativePath,
                        displayName = item.displayName,
                        mimeType = item.mimeType,
                        mediaType = item.mediaType,
                        sizeBytes = item.sizeBytes,
                        dateTakenMs = item.dateTakenMs,
                        dateModifiedSec = item.dateModifiedSec,
                        dateAddedSec = item.dateAddedSec,
                        generationModified = item.generationModified,
                        sortTimeMs = item.sortTimeMs,
                        width = item.width,
                        height = item.height,
                        durationMs = item.durationMs,
                        bucketId = item.bucketId,
                        bucketName = item.bucketName,
                        fingerprint = item.fingerprint,
                    )
                }
            }
        }
    }

    /** Marks rows absent from the visible MediaStore ID set. Only `MISSING` or `NOT_VISIBLE`. */
    suspend fun markAbsent(
        volumeName: String,
        mediaStoreIds: Collection<Long>,
        status: SourceStatus,
    ): Int {
        require(status == SourceStatus.MISSING || status == SourceStatus.NOT_VISIBLE) {
            "Absent rows may only become MISSING or NOT_VISIBLE"
        }
        if (mediaStoreIds.isEmpty()) return 0
        var changed = 0
        database.withTransaction {
            mediaStoreIds.toList().chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
                changed += when (status) {
                    SourceStatus.MISSING -> localMedia.markMissing(volumeName, chunk)
                    else -> localMedia.markNotVisible(volumeName, chunk)
                }
            }
        }
        return changed
    }

    suspend fun markAllNotVisible(volumeName: String): Int =
        database.withTransaction { localMedia.markAllNotVisible(volumeName) }

    /** P5 Favorite action: Room-only update, inside the write coordinator's transaction. */
    suspend fun setFavorite(volumeName: String, mediaStoreId: Long, favorite: Boolean): Boolean =
        database.withTransaction {
            localMedia.setFavorite(volumeName, mediaStoreId, favorite) > 0
        }

    /** P6 multi-select favorite: one transaction, chunks stay below SQLite's bind limit. */
    suspend fun setFavorites(volumeIds: Map<String, Collection<Long>>, favorite: Boolean): Int {
        if (volumeIds.isEmpty()) return 0
        var changed = 0
        database.withTransaction {
            for ((volumeName, ids) in volumeIds) {
                ids.toList().chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
                    changed += localMedia.setFavorites(volumeName, chunk, favorite)
                }
            }
        }
        return changed
    }

    suspend fun idStatuses(volumeName: String): List<LocalMediaIdStatus> =
        localMedia.idStatuses(volumeName)

    suspend fun readCheckpoint(key: String): String? = checkpoints.value(key)

    suspend fun writeCheckpoint(key: String, value: String) {
        checkpoints.upsert(
            SyncCheckpointEntity(key = key, value = value, updatedAtMs = clock.nowMs()),
        )
    }

    private companion object {
        const val SQLITE_BIND_CHUNK = 500
    }
}
