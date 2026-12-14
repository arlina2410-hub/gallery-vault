package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.fault.FaultAction
import com.example.gallerypoc.core.backup.fault.FaultError
import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.fault.FaultPoint
import com.example.gallerypoc.core.backup.fault.InjectedFaultException
import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.test.assertFailsWith
class FaultInjectingTdGatewayTest {
    private val delegate = FakeTdGateway()
    private val injector = FaultInjector(killProcess = { error("KILL_PROCESS must not run in tests") })
    private val gateway = FaultInjectingTdGateway(delegate, injector)

    @Test
    fun `before-send fault stops the delegate send`() = runBlocking<Unit> {
        injector.install(FaultPoint.AFTER_BEGIN_UPLOAD_BEFORE_SEND, FaultAction.Throw)

        assertFailsWith<InjectedFaultException> { gateway.send(request()) }

        assertTrue(delegate.sentRequests.isEmpty())
    }

    @Test
    fun `after-send fault leaves the send in TDLib`() = runBlocking<Unit> {
        injector.install(
            FaultPoint.AFTER_TD_SEND_BEFORE_DB_COMMIT,
            FaultAction.EmitError(FaultError.FloodWait(30)),
        )

        val injected = assertFailsWith<InjectedFaultException> { gateway.send(request()) }

        assertEquals(FaultError.FloodWait(30), injected.faultError)
        assertEquals(1, delegate.sentRequests.size)
    }

    @Test
    fun `ack fault fires when a successful send is forwarded`() = runBlocking<Unit> {
        val coldGateway = ColdUpdatesGateway(
            TdGatewayUpdate.SendSucceeded(
                clientTxId = "tx-1",
                remoteRef = RemoteRef(messageId = 1, fileUniqueId = null, thumbUniqueId = null),
            ),
        )
        val gateway = FaultInjectingTdGateway(coldGateway, injector)
        injector.install(FaultPoint.BEFORE_ACK_COMMIT, FaultAction.Throw)

        val injected = assertFailsWith<InjectedFaultException> { gateway.updates.first() }

        assertEquals(FaultPoint.BEFORE_ACK_COMMIT, injected.point)
    }

    @Test
    fun `auth state is delegated`() {
        delegate.setAuthState(ProviderAuthState.NeedsAuthorization(AuthorizationStep.CODE))

        assertEquals(
            ProviderAuthState.NeedsAuthorization(AuthorizationStep.CODE),
            gateway.authState.value,
        )
    }

    private fun request() = TdSendRequest(
        clientTxId = "tx-1",
        documentPath = "/tmp/staged.jpg",
        mimeType = "image/jpeg",
        caption = "#gv_v1 {}",
    )

    /** Cold update flow so the fault always runs in the collector, never in an emitter's stack. */
    private class ColdUpdatesGateway(update: TdGatewayUpdate) : TdGateway {
        override val authState: StateFlow<ProviderAuthState> =
            MutableStateFlow(ProviderAuthState.Ready)

        override val account: StateFlow<TelegramAccount?> = MutableStateFlow(null)

        override val updates: Flow<TdGatewayUpdate> = flowOf(update)

        override suspend fun submitPhone(phoneNumber: String) = Unit

        override suspend fun submitCode(code: String) = Unit

        override suspend fun submitPassword(password: String) = Unit

        override suspend fun submitEmail(email: String) = Unit

        override suspend fun submitEmailCode(code: String) = Unit

        override suspend fun logOut() = Unit

        override suspend fun send(request: TdSendRequest) = TdSendHandle(request.clientTxId, 1)

        override suspend fun searchChatMessages(
            chatId: Long,
            query: String,
            fromMessageId: Long,
            limit: Int,
        ) = TdMessagePage(emptyList(), 0)

        override suspend fun getChatHistory(
            chatId: Long,
            fromMessageId: Long,
            limit: Int,
            onlyLocal: Boolean,
        ) = TdMessagePage(emptyList(), 0)

        override suspend fun getMessages(chatId: Long, messageIds: List<Long>) =
            messageIds.map { null }

        override suspend fun deleteMessages(chatId: Long, messageIds: List<Long>) = Unit

        override suspend fun downloadMessageOriginal(
            messageId: Long,
            dest: java.io.File,
            onProgress: (bytesDownloaded: Long) -> Unit,
        ) = Unit

        override suspend fun downloadMessageThumbnail(messageId: Long, dest: java.io.File) = Unit
    }
}
