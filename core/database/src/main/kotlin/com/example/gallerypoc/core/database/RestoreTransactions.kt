package com.example.gallerypoc.core.database

import android.util.Log
import androidx.room.withTransaction
import com.example.gallerypoc.core.database.entity.RestoreJobEntity
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.RestoreEvent
import com.example.gallerypoc.core.model.RestoreReducer
import com.example.gallerypoc.core.model.RestoreState
import com.example.gallerypoc.core.model.TransitionResult

/**
 * PRD §6.6/§7.2 restore-job coordinator. Every state change goes through [RestoreReducer] inside
 * one Room transaction; the engine only supplies the target state the PRD trigger table implies.
 */
class RestoreTransactions(
    private val database: GalleryDatabase,
    private val clock: Clock,
) {
    private val jobs = database.restoreJobDao()
    private val records = database.backupRecordDao()
    private val blobs = database.contentBlobDao()

    /** Creates a PENDING job for an existing backed-up record and its blob size. */
    suspend fun enqueue(
        recordId: Long,
        targetDisplayName: String,
        targetRelativePath: String,
    ): Long? = database.withTransaction {
        val record = records.findById(recordId) ?: return@withTransaction null
        val blob = blobs.find(record.blobSha256) ?: return@withTransaction null
        val now = clock.nowMs()
        jobs.insert(
            RestoreJobEntity(
                recordId = recordId,
                targetDisplayName = targetDisplayName,
                targetRelativePath = targetRelativePath,
                totalBytes = blob.sizeBytes,
                createdAtMs = now,
                updatedAtMs = now,
            ),
        )
    }

    suspend fun find(restoreId: Long): RestoreJobEntity? = jobs.find(restoreId)

    /** PENDING → DOWNLOADING; records the app-private staging path for recovery. */
    suspend fun begin(restoreId: Long, stagingPath: String): RestoreJobEntity? =
        transition(restoreId, RestoreState.DOWNLOADING) {
            it.copy(stagingPath = stagingPath, bytesDownloaded = 0)
        }

    suspend fun advance(restoreId: Long, target: RestoreState): RestoreJobEntity? =
        transition(restoreId, target) { it }

    /** Coalesced download progress; a progress write is not a state transition. */
    suspend fun progress(restoreId: Long, bytesDownloaded: Long) {
        jobs.updateProgress(restoreId, bytesDownloaded, clock.nowMs())
    }

    suspend fun complete(
        restoreId: Long,
        finalDisplayName: String,
        restoredContentUri: String,
    ): RestoreJobEntity? = transition(restoreId, RestoreState.COMPLETED) {
        it.copy(
            finalDisplayName = finalDisplayName,
            restoredContentUri = restoredContentUri,
            stagingPath = null,
            errorMessage = null,
        )
    }

    /** [message] must be sanitized: no paths, file names, phone numbers or captions. */
    suspend fun fail(
        restoreId: Long,
        target: RestoreState,
        message: String?,
    ): RestoreJobEntity? = transition(restoreId, target) {
        it.copy(stagingPath = null, errorMessage = message)
    }

    private suspend fun transition(
        restoreId: Long,
        target: RestoreState,
        mutate: (RestoreJobEntity) -> RestoreJobEntity,
    ): RestoreJobEntity? = database.withTransaction {
        val job = jobs.find(restoreId) ?: return@withTransaction null
        val next = when (val result = RestoreReducer.reduce(job.state, RestoreEvent(target))) {
            is TransitionResult.Allowed -> result.state
            is TransitionResult.Illegal -> {
                Log.w(TAG, "Illegal restore transition ${result.from.name} -> ${result.to.name}")
                return@withTransaction null
            }
        }
        val updated = mutate(job).copy(state = next, updatedAtMs = clock.nowMs())
        jobs.update(updated)
        updated
    }

    private companion object {
        const val TAG = "RestoreTransactions"
    }
}
