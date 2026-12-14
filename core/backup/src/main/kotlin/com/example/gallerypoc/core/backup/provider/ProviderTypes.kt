package com.example.gallerypoc.core.backup.provider

import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.RemoteRef
import java.io.File

/** Provider-neutral backup destination (PRD §6.3). */
data class BackupTarget(
    val targetId: String,
    val destinationType: DestinationType,
    val destinationChatId: Long? = null,
)

/** Static limits and features of a provider (PRD §4.4). */
data class ProviderCapabilities(
    val maxFileBytes: Long,
    val nativeThumbnails: Boolean,
    val serverSearch: Boolean,
)

/** Whether the provider can act for the user right now (PRD §4.4, §8.1). */
sealed interface ProviderAuthState {
    data object Ready : ProviderAuthState

    data class NeedsAuthorization(val step: AuthorizationStep) : ProviderAuthState

    data object SignedOut : ProviderAuthState

    data class Failed(val error: ProviderError) : ProviderAuthState
}

/** Provider-neutral credential step the auth UI is waiting for. */
enum class AuthorizationStep {
    PHONE,
    EMAIL,
    EMAIL_CODE,
    CODE,
    PASSWORD,
    OTHER,
}

/** Result of resolving a target before uploads start. */
sealed interface DestinationResult {
    data object Available : DestinationResult

    data class Unavailable(val error: ProviderError) : DestinationResult
}

/** One upload after staging and the write-ahead `beginUpload` commit (PRD §8.2). */
data class UploadRequest(
    val txId: String,
    val blobSha256: String,
    val source: File,
    val sizeBytes: Long,
    val mimeType: String,
    val displayName: String,
    val caption: String,
    val thumbnail: File? = null,
    val thumbnailWidth: Int = 0,
    val thumbnailHeight: Int = 0,
)

/** Returned once the provider has taken durable ownership of the send. */
data class UploadHandle(
    val txId: String,
    val pendingId: Long? = null,
)

/** Asynchronous provider outcome; acks are keyed by `client_tx_id`, never a temp id (PRD §8.2). */
sealed interface ProviderEvent {
    data class Progress(
        val txId: String,
        val bytesUploaded: Long,
        val totalBytes: Long,
    ) : ProviderEvent

    data class Acked(
        val txId: String,
        val remoteRef: RemoteRef,
    ) : ProviderEvent

    data class Failed(
        val txId: String,
        val error: ProviderError,
    ) : ProviderEvent
}

/** One parsed remote-index item. The caption carries the durable blob identity (PRD §8.5). */
data class RemoteEntry(
    val remoteRef: RemoteRef,
    val caption: CaptionV1,
)

/**
 * A send TDLib still owns but has not acknowledged (PRD §8.6 step 2). `failed` messages are never
 * resumed by TDLib and must be deleted before the item can be re-queued; pending ones may still
 * complete and must not be duplicated.
 */
data class PendingSend(
    val txId: String,
    val pendingId: Long?,
    val failed: Boolean,
)

/**
 * Outcome of `cancel` (PRD §7.1 pause-now). Only [Confirmed] or [Completed] allow the engine to
 * mark the attempt `CANCELLED` and delete staged bytes; [Ambiguous] forces reconciliation.
 */
sealed interface CancellationResult {
    data object Confirmed : CancellationResult

    data class Completed(val remoteRef: RemoteRef? = null) : CancellationResult

    data object Ambiguous : CancellationResult
}

/** Reconciliation answer for `findByTx` (PRD §8.5, §8.6). `Unknown` must be retried, not trusted. */
sealed interface RemoteLookup {
    data class Found(val entry: RemoteEntry) : RemoteLookup

    data object NotFound : RemoteLookup

    data class Unknown(val error: ProviderError) : RemoteLookup
}

/** Outcome of one `scanIndex` page. A null [nextCursor] means the scan is complete. */
data class ScanResult(
    val nextCursor: String?,
    val skippedMalformed: Int,
) {
    val done: Boolean get() = nextCursor == null
}

/** Provider failure that escaped as an exception. [ProviderError.message] must already be sanitized. */
class ProviderException(val error: ProviderError) :
    Exception("${error.kind}${error.code?.let { " $it" }.orEmpty()}")
