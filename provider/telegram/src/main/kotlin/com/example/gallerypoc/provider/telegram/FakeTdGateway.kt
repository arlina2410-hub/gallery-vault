package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** In-memory [TdGateway] for JVM tests; makes no TDLib calls. */
internal class FakeTdGateway : TdGateway {
    private val auth = MutableStateFlow<ProviderAuthState>(ProviderAuthState.Ready)
    private val accountFlow = MutableStateFlow<TelegramAccount?>(
        TelegramAccount(userId = 1L, isPremium = false, savedMessagesChatId = 2L),
    )
    private val updateFlow = MutableSharedFlow<TdGatewayUpdate>(extraBufferCapacity = 64)
    private val pending = LinkedHashMap<String, PendingFakeMessage>()
    private var nextPendingMessageId = 1L

    /** Keep sends pending instead of emitting an ack; simulates a kill after `sendMessage`. */
    var holdSends: Boolean = false

    /** On restart, promote held sends and emit their ack (TDLib resumed the send). */
    var resumePendingSendsOnRestart: Boolean = true

    /** On restart, keep held sends pending (TDLib retained them, e.g. offline). */
    var retainPendingSendsOnRestart: Boolean = true

    /** Search misses messages that history can still find (simulates TDLib server-search lag). */
    var searchLags: Boolean = false

    var sendError: ProviderError? = null
        private set

    /** Scripted remote index, newest-first order is applied by the fake when queried. */
    val historyMessages = mutableListOf<TdMessage>()

    /** When set, the first search attempt fails so the scanner must fall back to history. */
    var searchError: ProviderError? = null

    /** Simulates a server search that returns no results while history still has messages. */
    var searchReturnsEmpty: Boolean = false

    /** When set, chat-history paging fails; reconciliation must answer `Unknown`. */
    var historyError: ProviderError? = null

    val originalBytes = mutableMapOf<Long, ByteArray>()
    val thumbnailBytes = mutableMapOf<Long, ByteArray>()
    val searchRequests = mutableListOf<SearchRequest>()
    val historyRequests = mutableListOf<HistoryRequest>()
    val messageBatchRequests = mutableListOf<List<Long>>()

    val sentRequests = mutableListOf<TdSendRequest>()

    /** Test-only audit of submitted credentials. Production never stores them. */
    val submittedPhones = mutableListOf<String>()
    val submittedCodes = mutableListOf<String>()
    val submittedPasswords = mutableListOf<String>()
    val submittedEmails = mutableListOf<String>()

    override val authState: StateFlow<ProviderAuthState> = auth.asStateFlow()

    override val account: StateFlow<TelegramAccount?> = accountFlow.asStateFlow()

    override val updates: Flow<TdGatewayUpdate> = updateFlow.asSharedFlow()

    override suspend fun submitPhone(phoneNumber: String) {
        submittedPhones += phoneNumber
    }

    override suspend fun submitCode(code: String) {
        submittedCodes += code
    }

    override suspend fun submitPassword(password: String) {
        submittedPasswords += password
    }

    override suspend fun submitEmail(email: String) {
        submittedEmails += email
    }

    override suspend fun submitEmailCode(code: String) {
        submittedCodes += code
    }

    override suspend fun logOut() {
        auth.value = ProviderAuthState.SignedOut
    }

    override suspend fun send(request: TdSendRequest): TdSendHandle {
        sendError?.let { error ->
            sendError = null
            throw ProviderException(error)
        }
        sentRequests += request
        val pendingId = nextPendingMessageId++
        val fileUniqueId = "fake-file-$pendingId"
        val thumbUniqueId = request.thumbnailPath?.let { "fake-thumb-$pendingId" }
        val message = TdMessage(
            messageId = pendingId,
            dateEpochSeconds = 1_796_806_800L,
            sendingState = TdSendingState.Sent,
            caption = request.caption,
            document = TdDocument(
                fileName = request.documentPath.substringAfterLast('/'),
                mimeType = request.mimeType,
                sizeBytes = 0,
                fileUniqueId = fileUniqueId,
                thumbnail = thumbUniqueId?.let { TdThumbnail(it, width = 1, height = 1) },
            ),
        )
        if (holdSends) {
            pending[request.clientTxId] = PendingFakeMessage(message)
        } else {
            historyMessages += message
            updateFlow.emit(
                TdGatewayUpdate.SendSucceeded(
                    request.clientTxId,
                    RemoteRef(pendingId, fileUniqueId, thumbUniqueId),
                ),
            )
        }
        return TdSendHandle(request.clientTxId, pendingId)
    }

    override suspend fun searchChatMessages(
        chatId: Long,
        query: String,
        fromMessageId: Long,
        limit: Int,
    ): TdMessagePage {
        searchRequests += SearchRequest(chatId, query, fromMessageId, limit)
        searchError?.let { error ->
            searchError = null
            throw ProviderException(error)
        }
        if (searchReturnsEmpty || searchLags) {
            return TdMessagePage(emptyList(), nextFromMessageId = 0)
        }
        val candidates = historyMessages
            .filter { it.document != null && it.caption.contains(query, ignoreCase = true) }
            .sortedByDescending { it.messageId }
            .filter { fromMessageId == 0L || it.messageId < fromMessageId }
        return candidates.page(limit)
    }

    override suspend fun getChatHistory(
        chatId: Long,
        fromMessageId: Long,
        limit: Int,
        onlyLocal: Boolean,
    ): TdMessagePage {
        historyRequests += HistoryRequest(chatId, fromMessageId, limit)
        historyError?.let { throw ProviderException(it) }
        val pendingMessages = pending.values
            .filter { !it.failed }
            .map { it.message.copy(sendingState = TdSendingState.Pending) } +
            pending.values
                .filter { it.failed }
                .map { it.message.copy(sendingState = TdSendingState.Failed()) }
        val candidates = (historyMessages + pendingMessages)
            .sortedByDescending { it.messageId }
            .filter { fromMessageId == 0L || it.messageId < fromMessageId }
        return candidates.page(limit)
    }

    override suspend fun getMessages(chatId: Long, messageIds: List<Long>): List<TdMessage?> {
        messageBatchRequests += messageIds
        return messageIds.map { id ->
            historyMessages.firstOrNull { it.messageId == id }
                ?: pending.values.firstOrNull { it.message.messageId == id }?.let { entry ->
                    entry.message.copy(
                        sendingState = if (entry.failed) {
                            TdSendingState.Failed()
                        } else {
                            TdSendingState.Pending
                        },
                    )
                }
        }
    }

    override suspend fun deleteMessages(chatId: Long, messageIds: List<Long>) {
        historyMessages.removeAll { it.messageId in messageIds }
        pending.entries.removeAll { it.value.message.messageId in messageIds }
        messageIds.forEach {
            originalBytes.remove(it)
            thumbnailBytes.remove(it)
        }
    }

    /** Simulates a process restart with the scripted pending-send behaviour (T0-8). */
    suspend fun simulateRestart() {
        val promoted = mutableListOf<Pair<String, TdMessage>>()
        when {
            resumePendingSendsOnRestart -> {
                pending.forEach { (txId, entry) ->
                    val sent = entry.message.copy(sendingState = TdSendingState.Sent)
                    historyMessages += sent
                    promoted += txId to sent
                }
                pending.clear()
            }

            retainPendingSendsOnRestart -> Unit

            else -> pending.clear()
        }
        promoted.forEach { (txId, message) ->
            updateFlow.emit(
                TdGatewayUpdate.SendSucceeded(
                    txId,
                    RemoteRef(
                        message.messageId,
                        message.document?.fileUniqueId,
                        message.document?.thumbnail?.fileUniqueId,
                    ),
                ),
            )
        }
    }

    /** Simulates TDLib retaining an unsent message in the failed state. */
    fun failPendingSends() {
        pending.values.forEach { it.failed = true }
    }

    fun pendingTxIds(): List<String> = pending.keys.toList()

    override suspend fun downloadMessageOriginal(
        messageId: Long,
        dest: File,
        onProgress: (bytesDownloaded: Long) -> Unit,
    ) {
        val bytes = originalBytes[messageId]
            ?: throw ProviderException(ProviderError(404, "remote original missing", ProviderErrorKind.API))
        dest.parentFile?.mkdirs()
        dest.writeBytes(bytes)
        onProgress(bytes.size.toLong())
    }

    override suspend fun downloadMessageThumbnail(messageId: Long, dest: File) {
        val bytes = thumbnailBytes[messageId]
            ?: throw ProviderException(ProviderError(404, "remote thumbnail missing", ProviderErrorKind.API))
        dest.parentFile?.mkdirs()
        dest.writeBytes(bytes)
    }

    fun failNextSend(error: ProviderError) {
        sendError = error
    }

    fun setAuthState(state: ProviderAuthState) {
        auth.value = state
    }

    fun setAccount(account: TelegramAccount?) {
        accountFlow.value = account
    }

    suspend fun emit(update: TdGatewayUpdate) {
        updateFlow.emit(update)
    }

    private fun List<TdMessage>.page(limit: Int): TdMessagePage {
        val page = take(limit.coerceIn(1, 100))
        val next = if (size > page.size) page.lastOrNull()?.messageId ?: 0L else 0L
        return TdMessagePage(page, next)
    }

    private class PendingFakeMessage(
        val message: TdMessage,
        var failed: Boolean = false,
    )

    internal data class SearchRequest(
        val chatId: Long,
        val query: String,
        val fromMessageId: Long,
        val limit: Int,
    )

    internal data class HistoryRequest(
        val chatId: Long,
        val fromMessageId: Long,
        val limit: Int,
    )
}
