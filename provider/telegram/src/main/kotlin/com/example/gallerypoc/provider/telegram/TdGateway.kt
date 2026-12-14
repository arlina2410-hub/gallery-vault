package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Thin Kotlin seam over TDLib (PRD §4.3). No code outside this package may touch `org.drinkless`.
 * One process-wide TDLib client lives behind this interface.
 */
internal interface TdGateway {
    val authState: StateFlow<ProviderAuthState>

    /** Authorized Telegram account, available after [authState] reaches Ready. */
    val account: StateFlow<TelegramAccount?>

    val updates: Flow<TdGatewayUpdate>

    suspend fun submitPhone(phoneNumber: String)

    suspend fun submitCode(code: String)

    suspend fun submitPassword(password: String)

    suspend fun submitEmail(email: String)

    suspend fun submitEmailCode(code: String)

    suspend fun logOut()

    /** Hands the document to TDLib. Returns after TDLib accepts the request, not after the ack. */
    suspend fun send(request: TdSendRequest): TdSendHandle

    /** Searches the chat for documents carrying [query]; `nextFromMessageId` is 0 at the end. */
    suspend fun searchChatMessages(
        chatId: Long,
        query: String,
        fromMessageId: Long,
        limit: Int,
    ): TdMessagePage

    /** Pages the chat history newest-first; `nextFromMessageId` is 0 at the end. */
    suspend fun getChatHistory(
        chatId: Long,
        fromMessageId: Long,
        limit: Int,
        onlyLocal: Boolean = false,
    ): TdMessagePage

    /** Batched existence lookup; a null entry means the message no longer exists. */
    suspend fun getMessages(chatId: Long, messageIds: List<Long>): List<TdMessage?>

    /** Removes failed TDLib pending sends before their item is re-queued (PRD §8.6). */
    suspend fun deleteMessages(chatId: Long, messageIds: List<Long>)

    /** Re-resolves the message and downloads its document original into [dest]. */
    suspend fun downloadMessageOriginal(
        messageId: Long,
        dest: File,
        onProgress: (bytesDownloaded: Long) -> Unit,
    )

    /** Re-resolves the message and downloads only its document thumbnail into [dest]. */
    suspend fun downloadMessageThumbnail(messageId: Long, dest: File)
}

internal data class TdSendRequest(
    val clientTxId: String,
    val documentPath: String,
    val mimeType: String,
    val caption: String,
    val thumbnailPath: String? = null,
    val thumbnailWidth: Int = 0,
    val thumbnailHeight: Int = 0,
)

internal data class TdSendHandle(
    val clientTxId: String,
    val pendingMessageId: Long,
)

/** Updates the engine needs; acks are matched by the caption `tx`, never by a temp id (PRD §8.2). */
internal sealed interface TdGatewayUpdate {
    data class Progress(
        val clientTxId: String,
        val bytesUploaded: Long,
        val totalBytes: Long,
    ) : TdGatewayUpdate

    data class SendSucceeded(
        val clientTxId: String,
        val remoteRef: RemoteRef,
    ) : TdGatewayUpdate

    data class SendFailed(
        val clientTxId: String,
        val error: ProviderError,
    ) : TdGatewayUpdate
}


