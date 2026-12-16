package com.example.gallerypoc.core.media

import com.example.gallerypoc.core.database.MediaIndexTransactions
import com.example.gallerypoc.core.database.SyncCheckpointKeys
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SyncReason {
    START,
    RESUME,
    CONTENT_CHANGED,
    PERMISSION_CHANGED,
    MANUAL,
}

data class MediaSyncResult(
    val reason: SyncReason,
    val volumesProcessed: Int,
    val itemsUpserted: Int,
    val markedMissing: Int,
    val markedNotVisible: Int,
    val fullRescan: Boolean,
    val noAccess: Boolean,
)

/**
 * Indexes MediaStore images and videos into `local_media` (PRD §6.1, §10.2).
 *
 * First run and full rescans page newest-first in batches so the grid fills while indexing
 * continues. Android 11+ syncs by `GENERATION_MODIFIED`; API 29 uses `DATE_MODIFIED` with a small
 * overlap window. Every sync reconciles the visible ID set because delta queries do not report
 * deletions: absent rows become `MISSING` with full access and `NOT_VISIBLE` with partial access,
 * and are never deleted. Newly granted partial-access files keep old generations, so visible rows
 * that are unknown or were invisible/missing are re-read by ID.
 */
class MediaIndexer(
    private val transactions: MediaIndexTransactions,
    private val source: MediaStoreSource,
    private val accessProvider: MediaAccessProvider,
    private val batchSize: Int = DEFAULT_BATCH_SIZE,
    private val dateOverlapSec: Long = DEFAULT_DATE_OVERLAP_SEC,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    suspend fun sync(reason: SyncReason = SyncReason.MANUAL): MediaSyncResult {
        require(batchSize > 0) { "batchSize must be positive" }
        require(dateOverlapSec >= 0) { "dateOverlapSec must be non-negative" }
        return withContext(ioDispatcher) {
            mutex.withLock { syncLocked(reason) }
        }
    }

    suspend fun onPermissionChanged(): MediaSyncResult = sync(SyncReason.PERMISSION_CHANGED)

    private suspend fun syncLocked(reason: SyncReason): MediaSyncResult {
        val access = accessProvider.currentAccess()
        val volumes = source.volumeNames()

        if (access == MediaAccess.NONE) {
            var notVisible = 0
            for (volume in volumes) {
                notVisible += transactions.markAllNotVisible(volume)
            }
            return MediaSyncResult(
                reason = reason,
                volumesProcessed = volumes.size,
                itemsUpserted = 0,
                markedMissing = 0,
                markedNotVisible = notVisible,
                fullRescan = false,
                noAccess = true,
            )
        }

        val version = source.mediaStoreVersion()
        val storedVersion = transactions.readCheckpoint(SyncCheckpointKeys.MEDIA_VERSION)
        val versionChanged = storedVersion != version
        var itemsUpserted = 0
        var markedMissing = 0
        var markedNotVisible = 0
        var anyFullRescan = false

        for (volume in volumes) {
            val checkpointKey = SyncCheckpointKeys.mediaGeneration(volume)
            val storedCheckpoint = transactions.readCheckpoint(checkpointKey)
            val outcome = if (versionChanged || storedCheckpoint == null) {
                anyFullRescan = true
                fullScanVolume(volume, access, checkpointKey)
            } else {
                deltaScanVolume(
                    volumeName = volume,
                    access = access,
                    checkpointKey = checkpointKey,
                    storedCheckpoint = storedCheckpoint,
                )
            }
            itemsUpserted += outcome.upserted
            markedMissing += outcome.missing
            markedNotVisible += outcome.notVisible
        }

        transactions.writeCheckpoint(SyncCheckpointKeys.MEDIA_VERSION, version)
        return MediaSyncResult(
            reason = reason,
            volumesProcessed = volumes.size,
            itemsUpserted = itemsUpserted,
            markedMissing = markedMissing,
            markedNotVisible = markedNotVisible,
            fullRescan = anyFullRescan,
            noAccess = false,
        )
    }

    private suspend fun fullScanVolume(
        volumeName: String,
        access: MediaAccess,
        checkpointKey: String,
    ): VolumeOutcome {
        var offset = 0
        var upserted = 0
        var maxGeneration: Long? = null
        var maxDateModifiedSec: Long? = null

        while (true) {
            val batch = source.queryNewestFirst(volumeName, INDEXED_MEDIA_TYPES, offset, batchSize)
            if (batch.isEmpty()) break
            transactions.upsertBatch(batch.map { it.toEntity() })
            upserted += batch.size
            for (item in batch) {
                maxGeneration = maxOfNullable(maxGeneration, item.generationModified)
                maxDateModifiedSec = maxOfNullable(maxDateModifiedSec, item.dateModifiedSec)
            }
            offset += batch.size
            if (batch.size < batchSize) break
        }

        val reconcile = reconcileVisibleIds(volumeName, access)
        upserted += reconcile.upserted
        maxGeneration = maxOfNullable(maxGeneration, reconcile.maxGeneration)
        maxDateModifiedSec = maxOfNullable(maxDateModifiedSec, reconcile.maxDateModifiedSec)
        writeCheckpoint(
            checkpointKey = checkpointKey,
            maxGeneration = maxGeneration,
            maxDateModifiedSec = maxDateModifiedSec,
        )
        return VolumeOutcome(
            upserted = upserted,
            missing = reconcile.missing,
            notVisible = reconcile.notVisible,
        )
    }

    private suspend fun deltaScanVolume(
        volumeName: String,
        access: MediaAccess,
        checkpointKey: String,
        storedCheckpoint: String,
    ): VolumeOutcome {
        val previous = storedCheckpoint.toLongOrNull() ?: 0L
        var offset = 0
        var upserted = 0
        var maxGeneration: Long? = null
        var maxDateModifiedSec: Long? = null

        if (source.supportsGeneration) {
            var highest = previous
            while (true) {
                val batch = source.queryModifiedSinceGeneration(
                    volumeName = volumeName,
                    mediaTypes = INDEXED_MEDIA_TYPES,
                    sinceGeneration = previous,
                    offset = offset,
                    limit = batchSize,
                )
                if (batch.isEmpty()) break
                transactions.upsertBatch(batch.map { it.toEntity() })
                upserted += batch.size
                for (item in batch) highest = maxOf(highest, item.generationModified)
                offset += batch.size
                if (batch.size < batchSize) break
            }
            maxGeneration = highest
        } else {
            val threshold = (previous - dateOverlapSec).coerceAtLeast(0L)
            var highest = previous
            while (true) {
                val batch = source.queryModifiedSinceDateSec(
                    volumeName = volumeName,
                    mediaTypes = INDEXED_MEDIA_TYPES,
                    sinceDateSec = threshold,
                    offset = offset,
                    limit = batchSize,
                )
                if (batch.isEmpty()) break
                transactions.upsertBatch(batch.map { it.toEntity() })
                upserted += batch.size
                for (item in batch) highest = maxOf(highest, item.dateModifiedSec)
                offset += batch.size
                if (batch.size < batchSize) break
            }
            maxDateModifiedSec = highest
        }

        val reconcile = reconcileVisibleIds(volumeName, access)
        upserted += reconcile.upserted
        maxGeneration = maxOfNullable(maxGeneration, reconcile.maxGeneration)
        maxDateModifiedSec = maxOfNullable(maxDateModifiedSec, reconcile.maxDateModifiedSec)
        writeCheckpoint(
            checkpointKey = checkpointKey,
            maxGeneration = maxGeneration,
            maxDateModifiedSec = maxDateModifiedSec,
        )
        return VolumeOutcome(
            upserted = upserted,
            missing = reconcile.missing,
            notVisible = reconcile.notVisible,
        )
    }

    private suspend fun reconcileVisibleIds(
        volumeName: String,
        access: MediaAccess,
    ): ReconcileOutcome {
        val visibleIds = source.visibleIds(volumeName, INDEXED_MEDIA_TYPES).toHashSet()
        val existing = transactions.idStatuses(volumeName)
            .associate { it.mediaStoreId to it.sourceStatus }

        val needsMetadata = visibleIds.filter { id ->
            val status = existing[id]
            status == null || status == SourceStatus.MISSING || status == SourceStatus.NOT_VISIBLE
        }

        var upserted = 0
        var maxGeneration: Long? = null
        var maxDateModifiedSec: Long? = null
        val idChunkSize = batchSize.coerceAtMost(MAX_IDS_PER_QUERY)
        for (chunk in needsMetadata.chunked(idChunkSize)) {
            val items = source.queryByIds(volumeName, INDEXED_MEDIA_TYPES, chunk)
            if (items.isEmpty()) continue
            transactions.upsertBatch(items.map { it.toEntity() })
            upserted += items.size
            for (item in items) {
                maxGeneration = maxOfNullable(maxGeneration, item.generationModified)
                maxDateModifiedSec = maxOfNullable(maxDateModifiedSec, item.dateModifiedSec)
            }
        }

        val absentIds = existing.keys.filter { it !in visibleIds }
        var missing = 0
        var notVisible = 0
        if (absentIds.isNotEmpty()) {
            if (access == MediaAccess.PARTIAL) {
                notVisible = transactions.markAbsent(
                    volumeName = volumeName,
                    mediaStoreIds = absentIds,
                    status = SourceStatus.NOT_VISIBLE,
                )
            } else {
                missing = transactions.markAbsent(
                    volumeName = volumeName,
                    mediaStoreIds = absentIds,
                    status = SourceStatus.MISSING,
                )
            }
        }

        return ReconcileOutcome(
            upserted = upserted,
            missing = missing,
            notVisible = notVisible,
            maxGeneration = maxGeneration,
            maxDateModifiedSec = maxDateModifiedSec,
        )
    }

    private suspend fun writeCheckpoint(
        checkpointKey: String,
        maxGeneration: Long?,
        maxDateModifiedSec: Long?,
    ) {
        val value = if (source.supportsGeneration) {
            (maxGeneration ?: 0L).toString()
        } else {
            (maxDateModifiedSec ?: 0L).toString()
        }
        transactions.writeCheckpoint(checkpointKey, value)
    }

    private data class VolumeOutcome(
        val upserted: Int,
        val missing: Int,
        val notVisible: Int,
    )

    private data class ReconcileOutcome(
        val upserted: Int,
        val missing: Int,
        val notVisible: Int,
        val maxGeneration: Long?,
        val maxDateModifiedSec: Long?,
    )

    private fun maxOfNullable(current: Long?, candidate: Long?): Long? = when {
        current == null -> candidate
        candidate == null -> current
        else -> maxOf(current, candidate)
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 200
        const val DEFAULT_DATE_OVERLAP_SEC = 5L
        private const val MAX_IDS_PER_QUERY = 500
    }
}
