package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.BackupStorageProvider
import com.example.gallerypoc.core.backup.provider.BackupTarget
import com.example.gallerypoc.core.backup.provider.CancellationResult
import com.example.gallerypoc.core.backup.provider.DestinationResult
import com.example.gallerypoc.core.backup.provider.PendingSend
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderCapabilities
import com.example.gallerypoc.core.backup.provider.ProviderEvent
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.RemoteEntry
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.backup.provider.ScanResult
import com.example.gallerypoc.core.backup.provider.UploadHandle
import com.example.gallerypoc.core.backup.provider.UploadRequest
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.SizeLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Phase 0 Telegram read path (PRD §8.5). Uploads delegate to [TdGateway.send]; the read methods
 * here back the index rebuild, cloud thumbnails, existence audit and verified restore.
 */
class TelegramBackupStorageProvider internal constructor(
    private val gateway: TdGateway,
    private val scanner: RemoteIndexScanner,
) : BackupStorageProvider {
    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        maxFileBytes = SizeLimits.FREE_MAX_BYTES,
        nativeThumbnails = true,
        serverSearch = true,
    )

    override val authState: StateFlow<ProviderAuthState> get() = gateway.authState

    /** TDLib temp id per tx, kept only for pause-now; never persisted (PRD §8.6). */
    private val pendingIdByTx = ConcurrentHashMap<String, Long>()

    override val events: Flow<ProviderEvent> = gateway.updates
        .onEach { update ->
            when (update) {
                is TdGatewayUpdate.SendSucceeded -> pendingIdByTx.remove(update.clientTxId)
                is TdGatewayUpdate.SendFailed -> pendingIdByTx.remove(update.clientTxId)
                is TdGatewayUpdate.Progress -> Unit
            }
        }
        .map { update ->
            when (update) {
                is TdGatewayUpdate.Progress -> ProviderEvent.Progress(
                    txId = update.clientTxId,
                    bytesUploaded = update.bytesUploaded,
                    totalBytes = update.totalBytes,
                )
                is TdGatewayUpdate.SendSucceeded -> ProviderEvent.Acked(update.clientTxId, update.remoteRef)
                is TdGatewayUpdate.SendFailed -> ProviderEvent.Failed(update.clientTxId, update.error)
            }
        }

    override suspend fun resolveDestination(target: BackupTarget): DestinationResult =
        when (gateway.authState.value) {
            ProviderAuthState.Ready -> DestinationResult.Available
            else -> DestinationResult.Unavailable(authRequired())
        }

    override suspend fun upload(req: UploadRequest): UploadHandle {
        val account = gateway.account.value
        if (account == null || gateway.authState.value !is ProviderAuthState.Ready) {
            throw ProviderException(authRequired())
        }
        // PRD §8.2: local pre-check against the account limit; a server size error wins later.
        if (SizeLimits.exceedsLimit(req.sizeBytes, account.isPremium)) {
            throw ProviderException(
                ProviderError(400, "FILE_TOO_BIG", ProviderErrorKind.API),
            )
        }
        val handle = gateway.send(
            TdSendRequest(
                clientTxId = req.txId,
                documentPath = req.source.absolutePath,
                mimeType = req.mimeType,
                caption = req.caption,
                thumbnailPath = req.thumbnail?.absolutePath,
                thumbnailWidth = req.thumbnailWidth,
                thumbnailHeight = req.thumbnailHeight,
            ),
        )
        pendingIdByTx[req.txId] = handle.pendingMessageId
        return UploadHandle(handle.clientTxId, handle.pendingMessageId)
    }

    private val reconciliation = TdGatewayReconciliationSource(
        gateway,
        chatId = { gateway.account.value?.savedMessagesChatId },
    )

    override suspend fun findByTx(txId: String, sinceMs: Long): RemoteLookup =
        reconciliation.findByTx(txId, sinceMs)

    override suspend fun pendingSends(): List<PendingSend> = reconciliation.pendingSends()

    override suspend fun deletePendingSend(txId: String): Boolean =
        reconciliation.deletePendingSend(txId)

    override suspend fun scanIndex(
        cursor: String?,
        onPage: suspend (List<RemoteEntry>) -> Unit,
    ): ScanResult {
        val summary = scanner.scan(chatId(), cursor) { entries, _ -> onPage(entries) }
        return ScanResult(
            nextCursor = summary.cursor.takeUnless { summary.done },
            skippedMalformed = summary.skippedMalformed,
        )
    }

    /** One page for the harness/rebuild loop, so its cursor commits with the entries. */
    suspend fun scanIndexPage(cursor: String?): RemoteIndexPage = scanner.scanPage(chatId(), cursor)

    override suspend fun exists(refs: List<RemoteRef>): Map<RemoteRef, Boolean> {
        if (refs.isEmpty()) return emptyMap()
        val chat = chatId()
        val result = LinkedHashMap<RemoteRef, Boolean>(refs.size)
        for (chunk in refs.chunked(MAX_EXISTS_BATCH)) {
            val messages = gateway.getMessages(chat, chunk.map { it.messageId })
            chunk.forEachIndexed { index, ref ->
                result[ref] = messages.getOrNull(index)?.document != null
            }
        }
        return result
    }

    override suspend fun download(ref: RemoteRef, dest: File, onProgress: (Long) -> Unit) {
        gateway.downloadMessageOriginal(ref.messageId, dest, onProgress)
    }

    override suspend fun downloadThumbnail(ref: RemoteRef, dest: File) {
        gateway.downloadMessageThumbnail(ref.messageId, dest)
    }

    /**
     * PRD §7.1 pause-now. A still-pending/failed TDLib message is deleted and verified gone; an
     * already-sent message reports completion with its durable ref. Anything else is ambiguous.
     */
    override suspend fun cancel(txId: String): CancellationResult {
        val chatId = gateway.account.value?.savedMessagesChatId ?: return CancellationResult.Ambiguous
        val pendingId = pendingIdByTx[txId] ?: return CancellationResult.Ambiguous
        return try {
            val message = gateway.getMessages(chatId, listOf(pendingId)).firstOrNull()
                ?: return CancellationResult.Ambiguous
            when (message.sendingState) {
                is TdSendingState.Sent -> {
                    pendingIdByTx.remove(txId)
                    CancellationResult.Completed(
                        RemoteRef(
                            messageId = message.messageId,
                            fileUniqueId = message.document?.fileUniqueId,
                            thumbUniqueId = message.document?.thumbnail?.fileUniqueId,
                        ),
                    )
                }
                is TdSendingState.Pending, is TdSendingState.Failed -> {
                    gateway.deleteMessages(chatId, listOf(pendingId))
                    val stillThere = gateway.getMessages(chatId, listOf(pendingId)).firstOrNull()
                    if (stillThere == null) {
                        pendingIdByTx.remove(txId)
                        CancellationResult.Confirmed
                    } else {
                        CancellationResult.Ambiguous
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CancellationResult.Ambiguous
        }
    }

    private fun chatId(): Long = gateway.account.value?.savedMessagesChatId
        ?: throw ProviderException(authRequired())

    private fun authRequired() = ProviderError(401, "AUTH_REQUIRED", ProviderErrorKind.AUTHORIZATION)

    private companion object {
        const val MAX_EXISTS_BATCH = 100
    }
}
