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
    private val accountFlow = MutableStateFlow<TelegramAccount?>(
        TelegramAccount(userId = 1L, isPremium = false, savedMessagesChatId = 2L),
    )
    private val updateFlow = MutableSharedFlow<TdGatewayUpdate>(extraBufferCapacity = 64)
    private var nextPendingMessageId = 1L

    var sendError: ProviderError? = null
        private set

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

    fun setAccount(account: TelegramAccount?) {
        accountFlow.value = account
    }

    suspend fun emit(update: TdGatewayUpdate) {
        updateFlow.emit(update)
    }
}
