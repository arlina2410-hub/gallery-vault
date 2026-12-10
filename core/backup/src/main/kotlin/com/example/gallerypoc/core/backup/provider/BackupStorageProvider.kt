package com.example.gallerypoc.core.backup.provider

import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * The only seam between the backup engine and a storage backend (PRD §4.4).
 *
 * Semantics are normative: [upload] returns only after a durable hand-off, acks are matched by
 * `client_tx_id`, and local and remote deletion stay independent. Implementations must not
 * expose provider SDK types here.
 */
interface BackupStorageProvider {
    val capabilities: ProviderCapabilities

    val authState: StateFlow<ProviderAuthState>

    /** Progress, ack and failure events for sends previously handed off via [upload]. */
    val events: Flow<ProviderEvent>

    suspend fun resolveDestination(target: BackupTarget): DestinationResult

    /** Hands the staged object off. Throws [ProviderException] when the hand-off itself fails. */
    suspend fun upload(req: UploadRequest): UploadHandle

    /**
     * Looks for a durable remote message carrying [txId] at or after [sinceMs].
     * A search-only `NotFound` is not trustworthy until the bounded history window also misses.
     */
    suspend fun findByTx(txId: String, sinceMs: Long): RemoteLookup

    /**
     * Pages through the destination index. Each page is delivered to [onPage]; the caller applies
     * it transactionally before the next page is requested. Malformed entries are counted and skipped.
     */
    suspend fun scanIndex(
        cursor: String?,
        onPage: suspend (List<RemoteEntry>) -> Unit,
    ): ScanResult

    suspend fun exists(refs: List<RemoteRef>): Map<RemoteRef, Boolean>

    suspend fun download(ref: RemoteRef, dest: File, onProgress: (Long) -> Unit)

    suspend fun downloadThumbnail(ref: RemoteRef, dest: File)

    /** Best effort. Ambiguous cancellation is reconciled on restart, never assumed successful. */
    suspend fun cancel(txId: String)
}
