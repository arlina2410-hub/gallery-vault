package com.example.gallerypoc.core.backup.provider

/**
 * The remote-existence seam used by startup recovery (PRD §8.5, §8.6). [BackupStorageProvider]
 * implements it; a provider SDK adapter may implement it directly in Phase 0.
 */
interface ReconciliationSource {
    /**
     * Looks for a durable remote message carrying [txId] at or after [sinceMs]. A search-only
     * `NotFound` is not trustworthy until the bounded history window also misses.
     */
    suspend fun findByTx(txId: String, sinceMs: Long): RemoteLookup

    /** Messages in the destination chat TDLib has not delivered yet, pending or failed. */
    suspend fun pendingSends(): List<PendingSend>

    /** Deletes the pending/failed message for [txId]. Idempotent; false when it could not be removed. */
    suspend fun deletePendingSend(txId: String): Boolean
}
