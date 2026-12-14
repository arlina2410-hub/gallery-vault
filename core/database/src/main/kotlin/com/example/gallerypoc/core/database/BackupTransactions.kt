package com.example.gallerypoc.core.database

import android.util.Log
import androidx.room.withTransaction
import com.example.gallerypoc.core.database.entity.BackupRecordEntity
import com.example.gallerypoc.core.database.entity.ContentBlobEntity
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.database.entity.SyncCheckpointEntity
import com.example.gallerypoc.core.database.entity.UploadAttemptEntity
import com.example.gallerypoc.core.model.AttemptOutcome
import com.example.gallerypoc.core.model.BackupEvent
import com.example.gallerypoc.core.model.BackupReducer
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.ClassifiedError
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.RemoteIndexEntry
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.TargetStatus
import com.example.gallerypoc.core.model.TransitionResult

/**
 * The PRD §6.8 contracts. Every method runs in one Room transaction, and record state changes
 * only through [BackupReducer]: an illegal transition is logged and written as nothing.
 */
class BackupTransactions(
    private val database: GalleryDatabase,
    private val clock: Clock,
) {
    private val targets = database.backupTargetDao()
    private val records = database.backupRecordDao()
    private val attempts = database.uploadAttemptDao()
    private val blobs = database.contentBlobDao()
    private val localMedia = database.localMediaDao()
    private val checkpoints = database.syncCheckpointDao()

    /** Creates a QUEUED record, or does nothing when (target, blob) already has one. */
    suspend fun enqueueBackup(blobSha256: String, targetId: String): Long? = database.withTransaction {
        insertQueuedRecord(blobSha256, targetId)
    }

    /**
     * Harness picker path: create/reuse the blob and its QUEUED record in one transaction, so the
     * record's blob FK is always satisfied and `:core:media` never writes a DAO directly.
     */
    suspend fun enqueueBackup(blob: ContentBlobEntity, targetId: String): Long? = database.withTransaction {
        blobs.insertIgnore(blob)
        insertQueuedRecord(blob.sha256, targetId)
    }

    /** Picker path with the durable local row the upload engine needs to re-open the source. */
    suspend fun enqueueBackup(
        blob: ContentBlobEntity,
        media: LocalMediaEntity,
        targetId: String,
    ): Long? = database.withTransaction {
        blobs.insertIgnore(blob)
        localMedia.upsert(media)
        insertQueuedRecord(blob.sha256, targetId)
    }

    private suspend fun insertQueuedRecord(blobSha256: String, targetId: String): Long? {
        if (records.findByTargetAndBlob(targetId, blobSha256) != null) {
            return null
        }
        return records.insert(
            BackupRecordEntity(
                targetId = targetId,
                blobSha256 = blobSha256,
                state = BackupState.QUEUED,
                updatedAtMs = clock.nowMs(),
            ),
        )
    }

    suspend fun beginStaging(recordId: Long): Boolean = database.withTransaction {
        val record = records.findById(recordId) ?: return@withTransaction false
        val next = transition(record.state, BackupState.STAGING) ?: return@withTransaction false
        records.updateState(recordId, next, clock.nowMs())
        true
    }

    /**
     * Write-ahead (PRD §6.8, §8.2): the attempt row and UPLOADING state commit before the caller
     * is allowed to call `provider.upload()`. Repeating the same tx id returns the existing attempt.
     */
    suspend fun beginUpload(
        recordId: Long,
        clientTxId: String,
        stagedFilePath: String,
        stagedSha256: String,
        stagedBytes: Long,
    ): Long? = database.withTransaction {
        attempts.findByTx(clientTxId)?.let { return@withTransaction it.attemptId }

        val record = records.findById(recordId) ?: return@withTransaction null
        val next = transition(record.state, BackupState.UPLOADING) ?: return@withTransaction null
        val now = clock.nowMs()
        val attemptNo = (attempts.latestForRecord(recordId)?.attemptNo ?: 0) + 1
        val attemptId = attempts.insert(
            UploadAttemptEntity(
                recordId = recordId,
                attemptNo = attemptNo,
                clientTxId = clientTxId,
                stagedFilePath = stagedFilePath,
                stagedSha256 = stagedSha256,
                stagedBytes = stagedBytes,
                startedAtMs = now,
                outcome = AttemptOutcome.IN_FLIGHT,
            ),
        )
        records.beginUpload(recordId, next, clientTxId, now)
        attemptId
    }

    /**
     * Idempotent remote acknowledgement. Keyed by `client_tx_id`; an unknown tx or a repeated
     * call is a safe no-op. UPLOADING goes through COMMITTING to BACKED_UP, all in one transaction.
     */
    suspend fun commitAck(clientTxId: String, remoteRef: RemoteRef): Boolean = database.withTransaction {
        val attempt = attempts.findByTx(clientTxId) ?: return@withTransaction false
        val record = records.findById(attempt.recordId) ?: return@withTransaction false
        val now = clock.nowMs()

        if (record.state == BackupState.BACKED_UP || record.state == BackupState.INTEGRITY_VERIFIED) {
            if (attempt.outcome == AttemptOutcome.IN_FLIGHT) {
                attempts.complete(clientTxId, AttemptOutcome.SUCCEEDED, now)
            }
            return@withTransaction true
        }
        if (attempt.outcome != AttemptOutcome.IN_FLIGHT) return@withTransaction false

        // Validate the whole chain before the first write so an early return cannot leave a
        // half-applied state behind.
        val finalState = when (record.state) {
            BackupState.UPLOADING -> {
                val committing = transition(record.state, BackupState.COMMITTING)
                    ?: return@withTransaction false
                val backedUp = transition(committing, BackupState.BACKED_UP)
                    ?: return@withTransaction false
                records.updateState(record.recordId, committing, now)
                backedUp
            }
            // Startup recovery may have already moved the record; BACKED_UP is still legal there.
            else -> transition(record.state, BackupState.BACKED_UP) ?: return@withTransaction false
        }
        records.applyRemoteRef(
            recordId = record.recordId,
            state = finalState,
            messageId = remoteRef.messageId,
            fileUniqueId = remoteRef.fileUniqueId,
            thumbUniqueId = remoteRef.thumbUniqueId,
            acknowledgedAtMs = now,
            now = now,
        )
        attempts.complete(clientTxId, AttemptOutcome.SUCCEEDED, now)
        true
    }

    /** Applies a PRD §8.4 classification. Only an IN_FLIGHT attempt can fail. */
    suspend fun markFailure(clientTxId: String, classified: ClassifiedError): Boolean = database.withTransaction {
        val attempt = attempts.findByTx(clientTxId) ?: return@withTransaction false
        if (attempt.outcome != AttemptOutcome.IN_FLIGHT) return@withTransaction false

        val record = records.findById(attempt.recordId) ?: return@withTransaction false
        val next = transition(record.state, classified.state) ?: return@withTransaction false
        val now = clock.nowMs()
        records.applyFailure(
            recordId = record.recordId,
            state = next,
            pauseReason = classified.pauseReason,
            retryCount = classified.retryCount,
            nextRetryAtMs = classified.nextRetryAtMs,
            now = now,
        )
        attempts.complete(clientTxId, AttemptOutcome.FAILED, now)
        true
    }

    /** A due retry (or a manual retry) becomes eligible again and loses its scheduled time. */
    suspend fun makeRetryDue(recordId: Long): Boolean = database.withTransaction {
        val record = records.findById(recordId) ?: return@withTransaction false
        if (record.state !in RETRYABLE_STATES) return@withTransaction false
        val next = transition(record.state, BackupState.QUEUED) ?: return@withTransaction false
        records.clearRetry(recordId, next, clock.nowMs())
        true
    }

    /** Staging failed before an attempt row exists; still applies the §8.4 classification. */
    suspend fun markPreUploadFailure(recordId: Long, classified: ClassifiedError): Boolean =
        database.withTransaction {
            val record = records.findById(recordId) ?: return@withTransaction false
            // STAGING has no direct NEEDS_ATTENTION edge in PRD §7.1; use the retryable midpoint.
            val next = transition(record.state, classified.state)
                ?: transition(record.state, BackupState.FAILED_RETRYABLE)
                    ?.let { retryable -> transition(retryable, classified.state) }
                ?: return@withTransaction false
            records.applyFailure(
                recordId = record.recordId,
                state = next,
                pauseReason = classified.pauseReason,
                retryCount = classified.retryCount,
                nextRetryAtMs = classified.nextRetryAtMs,
                now = clock.nowMs(),
            )
            true
        }

    /**
     * Pause-now confirmed by the provider (PRD §7.1). The attempt is closed as CANCELLED and the
     * record is paused; the engine deletes staged bytes only after this commit.
     */
    suspend fun markCancelled(txId: String): Boolean = database.withTransaction {
        val attempt = attempts.findByTx(txId) ?: return@withTransaction false
        if (attempt.outcome != AttemptOutcome.IN_FLIGHT) return@withTransaction false
        val record = records.findById(attempt.recordId) ?: return@withTransaction false
        val next = transition(record.state, BackupState.PAUSED_USER) ?: return@withTransaction false
        val now = clock.nowMs()
        records.updateState(record.recordId, next, now)
        attempts.complete(txId, AttemptOutcome.CANCELLED, now)
        true
    }

    /**
     * Pause-now with an ambiguous provider answer (PRD §7.1): keep the attempt IN_FLIGHT and the
     * staging file, and let startup recovery decide whether the remote message exists.
     */
    suspend fun markReconciliationRequired(txId: String): Boolean = database.withTransaction {
        val attempt = attempts.findByTx(txId) ?: return@withTransaction false
        if (attempt.outcome != AttemptOutcome.IN_FLIGHT) return@withTransaction false
        val record = records.findById(attempt.recordId) ?: return@withTransaction false
        val next = transition(record.state, BackupState.RECONCILIATION_REQUIRED)
            ?: return@withTransaction false
        records.updateState(record.recordId, next, clock.nowMs())
        true
    }

    /** Engine-side state change that is not a failure classification (PRD §7.1). */
    suspend fun transitionTo(recordId: Long, target: BackupState): Boolean = database.withTransaction {
        val record = records.findById(recordId) ?: return@withTransaction false
        val next = transition(record.state, target) ?: return@withTransaction false
        records.updateState(recordId, next, clock.nowMs())
        true
    }

    /** Authorization left Ready: bulk AUTH_REQUIRED, never a per-item retry (PRD §8.4). */
    suspend fun markAuthRequiredForAll(): Int = database.withTransaction {
        val now = clock.nowMs()
        var changed = 0
        for (record in records.listAll()) {
            val next = transition(record.state, BackupState.AUTH_REQUIRED) ?: continue
            records.updateState(record.recordId, next, now)
            changed++
        }
        changed
    }

    /** Same-account re-authorization: bulk AUTH_REQUIRED -> QUEUED (PRD §7.1). */
    suspend fun requeueAuthRequired(targetId: String): Int = database.withTransaction {
        val now = clock.nowMs()
        var changed = 0
        for (record in records.listByTarget(targetId)) {
            if (record.state != BackupState.AUTH_REQUIRED) continue
            val next = transition(record.state, BackupState.QUEUED) ?: continue
            records.updateState(record.recordId, next, now)
            changed++
        }
        changed
    }

    /** Staged source changed during copy/hash: mark local row MODIFIED for rehash (PRD §8.2). */
    suspend fun markLocalSourceModified(volumeName: String, mediaStoreId: Long): Boolean =
        database.withTransaction {
            localMedia.markModifiedForRehash(volumeName, mediaStoreId) > 0
        }

    /**
     * PRD §8.6 step 1, database part: every IN_FLIGHT attempt forces its parent record to
     * RECONCILIATION_REQUIRED before any retry, and any record left in STAGING (killed before
     * `beginUpload`) returns to QUEUED. Attempts stay IN_FLIGHT until reconciliation decides their
     * outcome; the returned list tells the engine which staging files to keep.
     */
    suspend fun startupRecovery(): List<UploadAttemptEntity> = database.withTransaction {
        val inFlight = attempts.listInFlight()
        val now = clock.nowMs()
        for (attempt in inFlight) {
            val record = records.findById(attempt.recordId) ?: continue
            val next = transition(record.state, BackupState.RECONCILIATION_REQUIRED) ?: continue
            records.updateState(record.recordId, next, now)
        }
        for (record in records.listByState(BackupState.STAGING)) {
            val next = transition(record.state, BackupState.QUEUED) ?: continue
            records.updateState(record.recordId, next, now)
        }
        inFlight
    }

    /**
     * PRD §8.6 step 3: the remote message exists. Persists the complete remote reference, the
     * BACKED_UP state and the `RECONCILED_REMOTE` attempt outcome in one transaction. Idempotent.
     */
    suspend fun reconcileRemote(clientTxId: String, remoteRef: RemoteRef): Boolean = database.withTransaction {
        val attempt = attempts.findByTx(clientTxId) ?: return@withTransaction false
        val record = records.findById(attempt.recordId) ?: return@withTransaction false
        val now = clock.nowMs()

        if (record.state == BackupState.BACKED_UP || record.state == BackupState.INTEGRITY_VERIFIED) {
            if (attempt.outcome == AttemptOutcome.IN_FLIGHT) {
                attempts.complete(clientTxId, AttemptOutcome.RECONCILED_REMOTE, now)
            }
            return@withTransaction true
        }
        if (attempt.outcome != AttemptOutcome.IN_FLIGHT) return@withTransaction false

        val next = transition(record.state, BackupState.BACKED_UP) ?: return@withTransaction false
        records.applyRemoteRef(
            recordId = record.recordId,
            state = next,
            messageId = remoteRef.messageId,
            fileUniqueId = remoteRef.fileUniqueId,
            thumbUniqueId = remoteRef.thumbUniqueId,
            acknowledgedAtMs = now,
            now = now,
        )
        attempts.complete(clientTxId, AttemptOutcome.RECONCILED_REMOTE, now)
        true
    }

    /**
     * PRD §8.6 step 3: no remote message and no TDLib pending send. The attempt is closed as
     * ORPHANED and the record goes back to QUEUED with a fresh `client_tx_id` on the next attempt.
     */
    suspend fun reconcileAbsent(clientTxId: String): Boolean = database.withTransaction {
        val attempt = attempts.findByTx(clientTxId) ?: return@withTransaction false
        if (attempt.outcome != AttemptOutcome.IN_FLIGHT) return@withTransaction false
        val record = records.findById(attempt.recordId) ?: return@withTransaction false
        val next = transition(record.state, BackupState.QUEUED) ?: return@withTransaction false
        val now = clock.nowMs()
        records.requeue(record.recordId, next, now)
        attempts.complete(clientTxId, AttemptOutcome.ORPHANED, now)
        true
    }

    /** PRD §8.6 step 3: the remote answer is unknown, so the item may retry but must not duplicate. */
    suspend fun reconcileUnknown(clientTxId: String): Boolean = database.withTransaction {
        val attempt = attempts.findByTx(clientTxId) ?: return@withTransaction false
        if (attempt.outcome != AttemptOutcome.IN_FLIGHT) return@withTransaction false
        val record = records.findById(attempt.recordId) ?: return@withTransaction false
        val next = transition(record.state, BackupState.FAILED_RETRYABLE)
            ?: return@withTransaction false
        val now = clock.nowMs()
        records.updateState(record.recordId, next, now)
        attempts.complete(clientTxId, AttemptOutcome.FAILED, now)
        true
    }

    /**
     * Upserts blobs and BACKED_UP records for one remote index page, then advances the target's
     * cursor in the same transaction. Existing records keep an already stronger state and are only
     * updated when the reducer permits BACKED_UP.
     */
    suspend fun applyRemoteIndexPage(
        targetId: String,
        entries: List<RemoteIndexEntry>,
        cursor: String?,
    ): Int = database.withTransaction {
        val now = clock.nowMs()
        var applied = 0
        for (entry in entries) {
            blobs.insertIgnore(
                ContentBlobEntity(
                    sha256 = entry.blobSha256,
                    sizeBytes = entry.sizeBytes,
                    mimeType = entry.mimeType,
                    firstSeenAtMs = now,
                ),
            )
            val existing = records.findByTargetAndBlob(targetId, entry.blobSha256)
            if (existing == null) {
                records.insert(
                    BackupRecordEntity(
                        targetId = targetId,
                        blobSha256 = entry.blobSha256,
                        state = BackupState.BACKED_UP,
                        remoteMessageId = entry.remoteRef.messageId,
                        remoteFileUniqueId = entry.remoteRef.fileUniqueId,
                        remoteThumbUniqueId = entry.remoteRef.thumbUniqueId,
                        remoteAcknowledgedAtMs = now,
                        updatedAtMs = now,
                    ),
                )
            } else {
                val state = when (existing.state) {
                    BackupState.BACKED_UP, BackupState.INTEGRITY_VERIFIED -> existing.state
                    else -> transition(existing.state, BackupState.BACKED_UP) ?: continue
                }
                records.applyRemoteRef(
                    recordId = existing.recordId,
                    state = state,
                    messageId = entry.remoteRef.messageId,
                    fileUniqueId = entry.remoteRef.fileUniqueId,
                    thumbUniqueId = entry.remoteRef.thumbUniqueId,
                    acknowledgedAtMs = now,
                    now = now,
                )
            }
            applied++
        }
        if (cursor != null) {
            checkpoints.upsert(
                SyncCheckpointEntity(
                    key = SyncCheckpointKeys.remoteIndexCursor(targetId),
                    value = cursor,
                    updatedAtMs = now,
                ),
            )
        }
        applied
    }

    /** Persisted remote-index cursor for a target; null starts a fresh scan (PRD §8.5). */
    suspend fun remoteIndexCursor(targetId: String): String? =
        checkpoints.value(SyncCheckpointKeys.remoteIndexCursor(targetId))

    /** Starts the next rebuild from the newest message instead of resuming the old cursor. */
    suspend fun resetRemoteIndex(targetId: String) {
        checkpoints.delete(SyncCheckpointKeys.remoteIndexCursor(targetId))
    }

    /** Existence audit result: the remote message is gone, so the record is REMOTE_MISSING. */
    suspend fun markRemoteMissing(recordId: Long): Boolean = database.withTransaction {
        val record = records.findById(recordId) ?: return@withTransaction false
        val next = transition(record.state, BackupState.REMOTE_MISSING) ?: return@withTransaction false
        records.updateState(recordId, next, clock.nowMs())
        true
    }

    /**
     * Deactivates a target. ACCESS_LOST also bulk-moves every record whose state machine allows
     * REMOTE_ACCESS_LOST; INACTIVE_ACCOUNT_CHANGED leaves old records untouched (G12).
     */
    suspend fun deactivateTarget(targetId: String, status: TargetStatus): Boolean = database.withTransaction {
        if (targets.find(targetId) == null) return@withTransaction false
        targets.updateStatus(targetId = targetId, isActive = false, status = status)

        if (status == TargetStatus.ACCESS_LOST) {
            val now = clock.nowMs()
            for (record in records.listByTarget(targetId)) {
                val next = transition(record.state, BackupState.REMOTE_ACCESS_LOST) ?: continue
                records.updateState(record.recordId, next, now)
            }
        }
        true
    }

    private fun transition(from: BackupState, to: BackupState): BackupState? =
        when (val result = BackupReducer.reduce(from, BackupEvent(to))) {
            is TransitionResult.Allowed -> result.state
            is TransitionResult.Illegal -> {
                Log.w(TAG, "Illegal backup transition ${result.from.name} -> ${result.to.name}")
                null
            }
        }

    private companion object {
        const val TAG = "BackupTransactions"
        val RETRYABLE_STATES = setOf(
            BackupState.RATE_LIMITED,
            BackupState.FAILED_RETRYABLE,
            BackupState.NEEDS_ATTENTION,
        )
    }
}
