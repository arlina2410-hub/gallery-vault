package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-memory [TdGateway] for JVM tests; makes no TDLib calls. */
internal class FakeTdGateway : TdGateway {
    private val auth = MutableStateFlow<ProviderAuthState>(ProviderAuthState.Ready)
    private val updateFlow = MutableSharedFlow<TdGatewayUpdate>(extraBufferCapacity = 64)
    private var nextPendingMessageId = 1L

    var sendError: ProviderError? = null
        private set

    val sentRequests = mutableListOf<TdSendRequest>()

    override val authState: StateFlow<ProviderAuthState> = auth.asStateFlow()

    override val updates: Flow<TdGatewayUpdate> = updateFlow.asSharedFlow()

    override suspend fun send(request: TdSendRequest): TdSendHandle {
        sendError?.let { error ->
            sendError = null
            throw ProviderException(error)
        }
        sentRequests += request
        val pendingId = nextPendingMessageId++
        val ref = RemoteRef(
            messageId = pendingId,
            fileUniqueId = "fake-file-$pendingId",
            thumbUniqueId = request.thumbnailPath?.let { "fake-thumb-$pendingId" },
        )
        updateFlow.emit(TdGatewayUpdate.SendSucceeded(request.clientTxId, ref))
        return TdSendHandle(request.clientTxId, pendingId)
    }

    fun failNextSend(error: ProviderError) {
        sendError = error
    }

    fun setAuthState(state: ProviderAuthState) {
        auth.value = state
    }

    suspend fun emit(update: TdGatewayUpdate) {
        updateFlow.emit(update)
    }
}
