package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PRD §8.5/§8.6 and T0-8: lookup order, pending adoption/deletion and the duplicate count. */
class TdGatewayReconciliationSourceTest {
    private val gateway = FakeTdGateway()
    private val clock = FakeClock(NOW_MS)
    private val source = TdGatewayReconciliationSource(gateway, { CHAT_ID }, clock)

    @Test
    fun `search hit returns the complete remote ref`() = runBlocking<Unit> {
        gateway.historyMessages += message(42, "tx-1", SHA_A)

        val lookup = source.findByTx("tx-1", SINCE_MS)

        val found = lookup as RemoteLookup.Found
        assertEquals(42L, found.entry.remoteRef.messageId)
        assertEquals("file-42", found.entry.remoteRef.fileUniqueId)
        assertEquals("thumb-42", found.entry.remoteRef.thumbUniqueId)
        assertEquals(SHA_A, found.entry.caption.blobSha256)
        assertTrue(gateway.historyRequests.isEmpty())
    }

    @Test
    fun `search lag falls through to the history window`() = runBlocking<Unit> {
        gateway.searchLags = true
        gateway.historyMessages += message(42, "tx-1", SHA_A)

        val lookup = source.findByTx("tx-1", SINCE_MS)

        assertTrue(lookup is RemoteLookup.Found)
        assertEquals(1, gateway.searchRequests.size)
        assertEquals(1, gateway.historyRequests.size)
    }

    @Test
    fun `search failure falls through to the history window`() = runBlocking<Unit> {
        gateway.searchError = ProviderError(400, "search unsupported", ProviderErrorKind.API)
        gateway.historyMessages += message(42, "tx-1", SHA_A)

        assertTrue(source.findByTx("tx-1", SINCE_MS) is RemoteLookup.Found)
        assertEquals(1, gateway.historyRequests.size)
    }

    @Test
    fun `not found only after both search and history miss`() = runBlocking<Unit> {
        gateway.searchReturnsEmpty = true

        val lookup = source.findByTx("tx-1", SINCE_MS)

        assertEquals(RemoteLookup.NotFound, lookup)
        assertEquals(1, gateway.searchRequests.size)
        assertEquals(1, gateway.historyRequests.size)
    }

    @Test
    fun `a message older than the lookback is not believed`() = runBlocking<Unit> {
        gateway.historyMessages += message(42, "tx-1", SHA_A, dateEpochSeconds = 1L)

        assertEquals(RemoteLookup.NotFound, source.findByTx("tx-1", SINCE_MS))
    }

    @Test
    fun `unavailable chat or failed history answers unknown`() = runBlocking<Unit> {
        val noAccount = TdGatewayReconciliationSource(gateway, { null }, clock)
        assertTrue(noAccount.findByTx("tx-1", SINCE_MS) is RemoteLookup.Unknown)

        gateway.searchReturnsEmpty = true
        gateway.historyError = ProviderError(null, "network", ProviderErrorKind.NETWORK)
        assertTrue(source.findByTx("tx-1", SINCE_MS) is RemoteLookup.Unknown)
    }

    @Test
    fun `pending and failed sends are reported per tx`() = runBlocking<Unit> {
        gateway.holdSends = true
        gateway.send(request("tx-pending"))
        gateway.send(request("tx-failed"))
        gateway.failPendingSends()

        val pending = source.pendingSends()

        assertEquals(setOf("tx-pending", "tx-failed"), pending.map { it.txId }.toSet())
        assertTrue(pending.all { it.failed })
        assertTrue(pending.all { it.pendingId != null })
    }

    @Test
    fun `a pending send is not found by the remote lookup`() = runBlocking<Unit> {
        gateway.holdSends = true
        gateway.send(request("tx-pending"))

        assertEquals(RemoteLookup.NotFound, source.findByTx("tx-pending", SINCE_MS))
        assertEquals(listOf("tx-pending"), source.pendingSends().map { it.txId })
    }

    @Test
    fun `deleting a failed pending send removes it from the chat`() = runBlocking<Unit> {
        gateway.holdSends = true
        gateway.send(request("tx-1"))
        gateway.failPendingSends()

        assertTrue(source.deletePendingSend("tx-1"))

        assertTrue(source.pendingSends().isEmpty())
        assertTrue(gateway.getChatHistory(CHAT_ID, 0, 100).messages.isEmpty())
        assertFalse(source.deletePendingSend("tx-1"))
    }

    @Test
    fun `TDLib resumed the send after a restart`() = runBlocking<Unit> {
        gateway.holdSends = true
        gateway.send(request("tx-1"))
        gateway.simulateRestart()

        val lookup = source.findByTx("tx-1", SINCE_MS)
        assertTrue(lookup is RemoteLookup.Found)
        assertTrue(source.pendingSends().isEmpty())
    }

    @Test
    fun `TDLib retained the pending send after a restart`() = runBlocking<Unit> {
        gateway.holdSends = true
        gateway.send(request("tx-1"))
        gateway.resumePendingSendsOnRestart = false
        gateway.simulateRestart()

        assertEquals(RemoteLookup.NotFound, source.findByTx("tx-1", SINCE_MS))
        val pending = source.pendingSends().single()
        assertEquals("tx-1", pending.txId)
        assertFalse(pending.failed)
    }

    @Test
    fun `TDLib dropped the send after a restart`() = runBlocking<Unit> {
        gateway.holdSends = true
        gateway.send(request("tx-1"))
        gateway.resumePendingSendsOnRestart = false
        gateway.retainPendingSendsOnRestart = false
        gateway.simulateRestart()

        assertEquals(RemoteLookup.NotFound, source.findByTx("tx-1", SINCE_MS))
        assertTrue(source.pendingSends().isEmpty())
    }

    @Test
    fun `duplicate count is per sha and ignores pending messages`() = runBlocking<Unit> {
        gateway.historyMessages += message(1, "tx-1", SHA_A)
        gateway.historyMessages += message(2, "tx-2", SHA_A)
        gateway.historyMessages += message(3, "tx-3", SHA_B)
        gateway.holdSends = true
        gateway.send(request("tx-pending", sha = SHA_B))

        val counts = source.countBySha256()

        assertEquals(2, counts[SHA_A])
        assertEquals(1, counts[SHA_B])
        assertNull(counts["missing"])
    }

    private fun request(txId: String, sha: String = SHA_A) = TdSendRequest(
        clientTxId = txId,
        documentPath = "/tmp/$txId.jpg",
        mimeType = "image/jpeg",
        caption = caption(txId, sha),
        thumbnailPath = "/tmp/$txId-thumb.jpg",
    )

    private fun message(
        id: Long,
        txId: String,
        sha: String,
        dateEpochSeconds: Long = NOW_MS / 1_000,
    ) = TdMessage(
        messageId = id,
        dateEpochSeconds = dateEpochSeconds,
        sendingState = TdSendingState.Sent,
        caption = caption(txId, sha),
        document = TdDocument(
            fileName = "item-$id.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 1_024,
            fileUniqueId = "file-$id",
            thumbnail = TdThumbnail("thumb-$id", 4, 3),
        ),
    )

    private fun caption(txId: String, sha: String): String = CaptionV1Codec.encode(
        CaptionV1(
            txId = txId,
            blobSha256 = sha,
            sizeBytes = 1_024,
            timestampMs = 1_000,
            width = 4,
            height = 3,
            durationMs = null,
            mimeType = "image/jpeg",
            album = null,
            displayName = null,
        ),
    )

    private companion object {
        const val CHAT_ID = 2L
        const val NOW_MS = 1_796_806_800_000L
        const val SINCE_MS = NOW_MS - 10 * 60_000
        val SHA_A = "a".repeat(64)
        val SHA_B = "b".repeat(64)
    }
}
