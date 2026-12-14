package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.fault.FaultPoint
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

/**
 * Wraps a gateway with the §12 fault points that sit around the TDLib send and the ack commit.
 * The actual injector is debug-only; the release variant is a no-op.
 */
internal class FaultInjectingTdGateway(
    private val delegate: TdGateway,
    private val injector: FaultInjector,
) : TdGateway {
    override val authState: StateFlow<ProviderAuthState> get() = delegate.authState

    override val account: StateFlow<TelegramAccount?> get() = delegate.account

    override val updates: Flow<TdGatewayUpdate> = delegate.updates.map { update ->
        if (update is TdGatewayUpdate.SendSucceeded) {
            injector.trigger(FaultPoint.BEFORE_ACK_COMMIT)
        }
        update
    }

    override suspend fun submitPhone(phoneNumber: String) = delegate.submitPhone(phoneNumber)

    override suspend fun submitCode(code: String) = delegate.submitCode(code)

    override suspend fun submitPassword(password: String) = delegate.submitPassword(password)

    override suspend fun submitEmail(email: String) = delegate.submitEmail(email)

    override suspend fun submitEmailCode(code: String) = delegate.submitEmailCode(code)

    override suspend fun logOut() = delegate.logOut()

    override suspend fun send(request: TdSendRequest): TdSendHandle {
        injector.trigger(FaultPoint.AFTER_BEGIN_UPLOAD_BEFORE_SEND)
        val handle = delegate.send(request)
        injector.trigger(FaultPoint.AFTER_TD_SEND_BEFORE_DB_COMMIT)
        return handle
    }

    override suspend fun searchChatMessages(
        chatId: Long,
        query: String,
        fromMessageId: Long,
        limit: Int,
    ): TdMessagePage = delegate.searchChatMessages(chatId, query, fromMessageId, limit)

    override suspend fun getChatHistory(
        chatId: Long,
        fromMessageId: Long,
        limit: Int,
        onlyLocal: Boolean,
    ): TdMessagePage = delegate.getChatHistory(chatId, fromMessageId, limit, onlyLocal)

    override suspend fun getMessages(chatId: Long, messageIds: List<Long>): List<TdMessage?> =
        delegate.getMessages(chatId, messageIds)

    override suspend fun deleteMessages(chatId: Long, messageIds: List<Long>) =
        delegate.deleteMessages(chatId, messageIds)

    override suspend fun downloadMessageOriginal(
        messageId: Long,
        dest: java.io.File,
        onProgress: (bytesDownloaded: Long) -> Unit,
    ) = delegate.downloadMessageOriginal(messageId, dest, onProgress)

    override suspend fun downloadMessageThumbnail(messageId: Long, dest: java.io.File) =
        delegate.downloadMessageThumbnail(messageId, dest)
}
