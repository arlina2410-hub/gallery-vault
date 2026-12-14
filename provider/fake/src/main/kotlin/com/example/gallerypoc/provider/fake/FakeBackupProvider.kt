package com.example.gallerypoc.provider.fake

import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.BackupStorageProvider
import com.example.gallerypoc.core.backup.provider.BackupTarget
import com.example.gallerypoc.core.backup.provider.CancellationResult
import com.example.gallerypoc.core.backup.provider.DestinationResult
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderCapabilities
import com.example.gallerypoc.core.backup.provider.ProviderEvent
import com.example.gallerypoc.core.backup.provider.PendingSend
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.RemoteEntry
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.backup.provider.ScanResult
import com.example.gallerypoc.core.backup.provider.UploadHandle
import com.example.gallerypoc.core.backup.provider.UploadRequest
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.SizeLimits
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

/** Scriptable behaviour of [FakeBackupProvider]. Mutable so a test can change it between calls. */
class FakeProviderBehavior {
    var uploadDelayMs: Long = 0
    var downloadDelayMs: Long = 0

    /** Number of uploads that fail with [failure] before succeeding. */
    var failuresBeforeSuccess: Int = 0
    var failure: FakeFailure = FakeFailure.NetworkDrop

    /** Keep sends in the pending state and never emit their ack (crash-after-send simulation). */
    var holdSends: Boolean = false

    /** P0-08 switch: does TDLib resume pending sends after a restart? */
    var resumePendingSendsAfterRestart: Boolean = true

    /** Pause-now ambiguity: keep the pending send and let startup recovery decide. */
    var cancelAmbiguous: Boolean = false

    var maxFileBytes: Long = SizeLimits.FREE_MAX_BYTES
}

sealed interface FakeFailure {
    data object NetworkDrop : FakeFailure

    data object AuthLost : FakeFailure

    data object FileTooBig : FakeFailure

    data class FloodWait(val seconds: Long) : FakeFailure

    fun toProviderError(): ProviderError = when (this) {
        NetworkDrop -> ProviderError(null, "network drop", ProviderErrorKind.NETWORK)
        AuthLost -> ProviderError(401, "AUTH_LOST", ProviderErrorKind.AUTHORIZATION)
        FileTooBig -> ProviderError(400, "FILE_PARTS_INVALID", ProviderErrorKind.API)
        is FloodWait -> ProviderError(429, "FLOOD_WAIT_$seconds", ProviderErrorKind.API)
    }
}

/**
 * In-memory [BackupStorageProvider] for tests and the contract suite. Never used in production.
 *
 * The fake stores objects and thumbnails as byte arrays; it is not suitable for large media.
 * A "restart" promotes held sends only when [FakeProviderBehavior.resumePendingSendsAfterRestart]
 * is true, mirroring the two TDLib outcomes P0-08 must handle (PRD §8.6).
 */
class FakeBackupProvider(
    val behavior: FakeProviderBehavior = FakeProviderBehavior(),
    private val clock: Clock = FakeClock(1_796_806_800_000L),
) : BackupStorageProvider {
    private val lock = Any()
    private val messagesById = LinkedHashMap<Long, StoredMessage>()
    private val messageIdByTx = HashMap<String, Long>()
    private val pendingByTx = LinkedHashMap<String, StoredMessage>()
    private val failedByTx = LinkedHashMap<String, StoredMessage>()
    private var nextMessageId = 1_000L

    private val auth = MutableStateFlow<ProviderAuthState>(ProviderAuthState.Ready)
    private val eventFlow = MutableSharedFlow<ProviderEvent>(extraBufferCapacity = 256)

    /** Upload calls observed by this fake, including retried attempts. */
    @Volatile
    var uploadCount: Int = 0
        private set

    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        maxFileBytes = behavior.maxFileBytes,
        nativeThumbnails = true,
        serverSearch = false,
    )

    override val authState: StateFlow<ProviderAuthState> = auth.asStateFlow()

    override val events: Flow<ProviderEvent> = eventFlow.asSharedFlow()

    override suspend fun resolveDestination(target: BackupTarget): DestinationResult {
        if (target.targetId.isBlank()) {
            return DestinationResult.Unavailable(invalidTarget())
        }
        return when (auth.value) {
            ProviderAuthState.Ready -> DestinationResult.Available
            else -> DestinationResult.Unavailable(
                ProviderError(401, "AUTH_REQUIRED", ProviderErrorKind.AUTHORIZATION),
            )
        }
    }

    override suspend fun upload(req: UploadRequest): UploadHandle {
        uploadCount += 1
        if (behavior.uploadDelayMs > 0) delay(behavior.uploadDelayMs)

        val failure = synchronized(lock) {
            if (behavior.failuresBeforeSuccess > 0) {
                behavior.failuresBeforeSuccess -= 1
                behavior.failure
            } else {
                null
            }
        }
        if (failure != null) {
            val error = failure.toProviderError()
            eventFlow.emit(ProviderEvent.Failed(req.txId, error))
            throw ProviderException(error)
        }

        val bytes = req.source.readBytes()
        val thumbnail = req.thumbnail?.readBytes()

        val stored = synchronized(lock) {
            val existingRef = messageIdByTx[req.txId]?.let { id -> messagesById[id]?.ref }
                ?: pendingByTx[req.txId]?.ref
            if (existingRef != null) {
                return@synchronized StoredSend(existingRef, emitAck = false)
            }

            val ref = RemoteRef(
                messageId = nextMessageId++,
                fileUniqueId = "fake-file-${nextMessageId - 1}",
                thumbUniqueId = thumbnail?.let { "fake-thumb-${nextMessageId - 1}" },
            )
            val message = StoredMessage(
                ref = ref,
                txId = req.txId,
                caption = captionFor(req),
                bytes = bytes,
                thumbnail = thumbnail,
            )
            if (behavior.holdSends) {
                pendingByTx[req.txId] = message
            } else {
                store(message)
            }
            StoredSend(ref, emitAck = !behavior.holdSends)
        }

        if (stored.emitAck) {
            eventFlow.emit(ProviderEvent.Acked(req.txId, stored.ref))
        }
        return UploadHandle(txId = req.txId, pendingId = stored.ref.messageId)
    }

    override suspend fun findByTx(txId: String, sinceMs: Long): RemoteLookup = synchronized(lock) {
        // The fake has no server date; the tx identity is exact and `sinceMs` only bounds paging.
        val messageId = messageIdByTx[txId] ?: return@synchronized RemoteLookup.NotFound
        val message = messagesById[messageId] ?: return@synchronized RemoteLookup.NotFound
        RemoteLookup.Found(RemoteEntry(message.ref, message.caption))
    }

    override suspend fun pendingSends(): List<PendingSend> = synchronized(lock) {
        pendingByTx.map { (txId, message) -> PendingSend(txId, message.ref.messageId, failed = false) } +
            failedByTx.map { (txId, message) -> PendingSend(txId, message.ref.messageId, failed = true) }
    }

    override suspend fun deletePendingSend(txId: String): Boolean = synchronized(lock) {
        (pendingByTx.remove(txId) != null) or (failedByTx.remove(txId) != null)
    }

    override suspend fun scanIndex(
        cursor: String?,
        onPage: suspend (List<RemoteEntry>) -> Unit,
    ): ScanResult {
        val start = cursor?.toIntOrNull()?.takeIf { it >= 0 } ?: 0
        val snapshot = synchronized(lock) { messagesById.values.toList() }
        val page = snapshot.drop(start).take(PAGE_SIZE)
        onPage(page.map { RemoteEntry(it.ref, it.caption) })
        val next = start + page.size
        return ScanResult(
            nextCursor = if (next < snapshot.size) next.toString() else null,
            skippedMalformed = 0,
        )
    }

    override suspend fun exists(refs: List<RemoteRef>): Map<RemoteRef, Boolean> = synchronized(lock) {
        refs.associateWith { messagesById.containsKey(it.messageId) }
    }

    override suspend fun download(ref: RemoteRef, dest: File, onProgress: (Long) -> Unit) {
        val message = synchronized(lock) { messagesById[ref.messageId] }
            ?: throw ProviderException(notFound())
        if (behavior.downloadDelayMs > 0) delay(behavior.downloadDelayMs)

        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { sink ->
            var written = 0
            while (written < message.bytes.size) {
                val chunk = minOf(DOWNLOAD_CHUNK_BYTES, message.bytes.size - written)
                sink.write(message.bytes, written, chunk)
                written += chunk
                onProgress(written.toLong())
            }
            if (message.bytes.isEmpty()) onProgress(0)
        }
    }

    override suspend fun downloadThumbnail(ref: RemoteRef, dest: File) {
        val message = synchronized(lock) { messagesById[ref.messageId] }
            ?: throw ProviderException(notFound())
        val thumbnail = message.thumbnail ?: throw ProviderException(notFound())
        if (behavior.downloadDelayMs > 0) delay(behavior.downloadDelayMs)

        dest.parentFile?.mkdirs()
        dest.writeBytes(thumbnail)
    }

    override suspend fun cancel(txId: String): CancellationResult {
        if (behavior.cancelAmbiguous) return CancellationResult.Ambiguous
        synchronized(lock) { pendingByTx.remove(txId) }
        return CancellationResult.Confirmed
    }

    /** Simulates a process restart. Resumed sends are promoted and acknowledged (PRD §8.6). */
    suspend fun simulateRestart() {
        val resumed = synchronized(lock) {
            val survivors = if (behavior.resumePendingSendsAfterRestart) pendingByTx.values.toList() else emptyList()
            survivors.forEach(::store)
            pendingByTx.clear()
            failedByTx.clear()
            survivors
        }
        resumed.forEach { eventFlow.emit(ProviderEvent.Acked(it.txId, it.ref)) }
    }

    /** Simulates TDLib retaining an unsent message in the failed state (PRD §8.6 step 2). */
    fun markPendingFailed(txId: String) {
        synchronized(lock) {
            pendingByTx.remove(txId)?.let { failedByTx[txId] = it }
        }
    }

    fun setAuthState(state: ProviderAuthState) {
        auth.value = state
    }

    /** Test hook for duplicate/late provider events. */
    suspend fun emitEvent(event: ProviderEvent) {
        eventFlow.emit(event)
    }

    private fun store(message: StoredMessage) {
        messagesById[message.ref.messageId] = message
        messageIdByTx[message.txId] = message.ref.messageId
    }

    private fun captionFor(req: UploadRequest): CaptionV1 =
        CaptionV1Codec.decode(req.caption) ?: CaptionV1(
            txId = req.txId,
            blobSha256 = req.blobSha256,
            sizeBytes = req.sizeBytes,
            timestampMs = clock.nowMs(),
            width = 0,
            height = 0,
            durationMs = null,
            mimeType = req.mimeType,
            album = null,
            displayName = req.displayName,
        )

    private fun invalidTarget() = ProviderError(400, "invalid target", ProviderErrorKind.UNKNOWN)

    private fun notFound() = ProviderError(404, "remote item not found", ProviderErrorKind.API)

    private data class StoredMessage(
        val ref: RemoteRef,
        val txId: String,
        val caption: CaptionV1,
        val bytes: ByteArray,
        val thumbnail: ByteArray?,
    )

    private data class StoredSend(
        val ref: RemoteRef,
        val emitAck: Boolean,
    )

    private companion object {
        private const val PAGE_SIZE = 2
        private const val DOWNLOAD_CHUNK_BYTES = 1_024
    }
}
