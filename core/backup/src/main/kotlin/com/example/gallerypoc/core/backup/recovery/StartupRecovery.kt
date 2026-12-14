package com.example.gallerypoc.core.backup.recovery

import com.example.gallerypoc.core.backup.provider.PendingSend
import com.example.gallerypoc.core.backup.provider.ReconciliationSource
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.database.BackupTransactions
import com.example.gallerypoc.core.database.entity.UploadAttemptEntity
import com.example.gallerypoc.core.media.StagingManager
import java.io.File

/** What one startup pass did; the debug dump and the harness show these counts. */
data class RecoveryReport(
    val inFlightAttempts: Int = 0,
    val orphansDeleted: Int = 0,
    val adoptedPending: Int = 0,
    val reconciledRemote: Int = 0,
    val requeued: Int = 0,
    val failedUnknown: Int = 0,
    val pendingDeleted: Int = 0,
)

/**
 * PRD §8.6 startup recovery, run before any retry is allowed.
 *
 * 1. In-flight attempts force their records to RECONCILIATION_REQUIRED and unreferenced staging
 *    files are swept.
 * 2. TDLib-owned pending sends are checked through [ReconciliationSource]. A pending send is
 *    adopted (its ack will arrive) and never duplicated. A failed send is deleted, then the item
 *    is re-queued.
 * 3. Otherwise `findByTx` decides: Found → BACKED_UP + RECONCILED_REMOTE; NotFound → QUEUED;
 *    Unknown → FAILED_RETRYABLE.
 */
class StartupRecovery(
    private val transactions: BackupTransactions,
    private val source: ReconciliationSource,
    stagingDir: File,
) {
    private val staging = StagingManager(stagingDir)

    suspend fun run(): RecoveryReport {
        val inFlight = transactions.startupRecovery()
        var orphansDeleted = sweepOrphans(inFlight)

        val pending = try {
            source.pendingSends().associateBy(PendingSend::txId)
        } catch (_: Exception) {
            null
        }

        var adopted = 0
        var reconciled = 0
        var requeued = 0
        var failed = 0
        var pendingDeleted = 0

        for (attempt in inFlight) {
            val txId = attempt.clientTxId
            val pendingSend = pending?.get(txId)

            val lookup = try {
                source.findByTx(txId, sinceMs(attempt))
            } catch (_: Exception) {
                null
            }

            when (lookup) {
                is RemoteLookup.Found -> {
                    if (!transactions.reconcileRemote(txId, lookup.entry.remoteRef)) {
                        failed++
                        continue
                    }
                    // A surviving pending copy with the same tx would become a duplicate.
                    if (pendingSend != null && deletePending(txId)) pendingDeleted++
                    reconciled++
                    orphansDeleted += deleteStaged(attempt)
                }

                is RemoteLookup.NotFound -> {
                    if (pending == null) {
                        // The pending check itself failed: never re-queue while TDLib may still own it.
                        if (transactions.reconcileUnknown(txId)) failed++
                        orphansDeleted += deleteStaged(attempt)
                    } else if (pendingSend == null) {
                        if (transactions.reconcileAbsent(txId)) {
                            requeued++
                            orphansDeleted += deleteStaged(attempt)
                        } else {
                            failed++
                        }
                    } else if (!pendingSend.failed) {
                        // TDLib may still deliver it: keep the attempt open and never duplicate.
                        adopted++
                    } else if (deletePending(txId)) {
                        pendingDeleted++
                        if (transactions.reconcileAbsent(txId)) {
                            requeued++
                            orphansDeleted += deleteStaged(attempt)
                        } else {
                            failed++
                        }
                    } else {
                        // The failed message could not be removed; re-queuing would duplicate it.
                        if (transactions.reconcileUnknown(txId)) failed++
                    }
                }

                else -> {
                    if (transactions.reconcileUnknown(txId)) failed++
                    orphansDeleted += deleteStaged(attempt)
                }
            }
        }

        return RecoveryReport(
            inFlightAttempts = inFlight.size,
            orphansDeleted = orphansDeleted,
            adoptedPending = adopted,
            reconciledRemote = reconciled,
            requeued = requeued,
            failedUnknown = failed,
            pendingDeleted = pendingDeleted,
        )
    }

    private suspend fun deletePending(txId: String): Boolean = try {
        source.deletePendingSend(txId)
    } catch (_: Exception) {
        false
    }

    /** PRD §8.5: only messages newer than `started_at − 5 min` are considered. */
    private fun sinceMs(attempt: UploadAttemptEntity): Long =
        (attempt.startedAtMs - LOOKBACK_MS).coerceAtLeast(0)

    private fun sweepOrphans(inFlight: List<UploadAttemptEntity>): Int =
        staging.sweepOrphans(inFlight.mapNotNull { it.stagedFilePath })

    private fun deleteStaged(attempt: UploadAttemptEntity): Int {
        val path = attempt.stagedFilePath ?: return 0
        return if (staging.cleanup(File(path))) 1 else 0
    }

    private companion object {
        const val LOOKBACK_MS = 5 * 60 * 1000L
    }
}
