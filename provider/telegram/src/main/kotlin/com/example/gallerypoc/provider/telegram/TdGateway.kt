package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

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
    data class SendSucceeded(
        val clientTxId: String,
        val remoteRef: RemoteRef,
    ) : TdGatewayUpdate

    data class SendFailed(
        val clientTxId: String,
        val error: ProviderError,
    ) : TdGatewayUpdate
}
