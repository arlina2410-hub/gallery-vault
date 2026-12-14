package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.RemoteEntry
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteIndexScannerTest {
    private val gateway = FakeTdGateway()
    private val scanner = RemoteIndexScanner(gateway, pageSize = 2)

    @Test
    fun `pages search results and skips malformed captions`() = runBlocking<Unit> {
        gateway.historyMessages += listOf(
            message(5, caption("tx-5", "a".repeat(64))),
            message(4, "#gv_v1 not valid json"),
            message(3, caption("tx-3", "b".repeat(64))),
        )
        val pages = mutableListOf<Pair<List<RemoteEntry>, String>>()

        val summary = scanner.scan(CHAT_ID, null) { entries, cursor -> pages += entries to cursor }

        assertEquals(2, summary.pages)
        assertEquals(2, summary.entries)
        assertEquals(1, summary.skippedMalformed)
        assertTrue(summary.done)
        assertEquals(listOf("tx-5"), pages[0].first.map { it.caption.txId })
        assertEquals("search:4", pages[0].second)
        assertEquals(listOf("tx-3"), pages[1].first.map { it.caption.txId })
        assertEquals("done", pages[1].second)
        assertEquals(
            listOf(SearchRequest(0), SearchRequest(4)),
            gateway.searchRequests.map { SearchRequest(it.fromMessageId) },
        )
    }

    @Test
    fun `search failure falls back to history from the newest message`() = runBlocking<Unit> {
        gateway.searchError = ProviderError(400, "search unsupported", ProviderErrorKind.API)
        gateway.historyMessages += listOf(
            message(5, caption("tx-5", "a".repeat(64))),
            message(4, "not a gallery caption"),
            message(3, caption("tx-3", "b".repeat(64))),
        )

        val summary = scanner.scan(CHAT_ID, null) { _, _ -> }

        assertEquals(2, summary.pages)
        assertEquals(2, summary.entries)
        assertEquals(1, summary.skippedMalformed)
        assertTrue(summary.done)
        assertEquals(listOf(0L, 4L), gateway.historyRequests.map { it.fromMessageId })
    }

    @Test
    fun `empty search page falls back to history`() = runBlocking<Unit> {
        gateway.searchReturnsEmpty = true
        gateway.historyMessages += listOf(message(8, caption("tx-8", "c".repeat(64))))

        val summary = scanner.scan(CHAT_ID, null) { _, _ -> }

        assertEquals(1, summary.pages)
        assertEquals(1, summary.entries)
        assertTrue(summary.done)
        assertEquals(1, gateway.searchRequests.size)
        assertEquals(1, gateway.historyRequests.size)
    }

    @Test
    fun `history cursor resumes without searching`() = runBlocking<Unit> {
        gateway.historyMessages += listOf(
            message(6, caption("tx-6", "d".repeat(64))),
            message(4, caption("tx-4", "e".repeat(64))),
            message(2, caption("tx-2", "f".repeat(64))),
        )

        val summary = scanner.scan(CHAT_ID, "history:4") { _, _ -> }

        assertEquals(1, summary.pages)
        assertEquals(1, summary.entries)
        assertTrue(summary.done)
        assertTrue(gateway.searchRequests.isEmpty())
        assertEquals(listOf(4L), gateway.historyRequests.map { it.fromMessageId })
    }

    @Test
    fun `done cursor performs no requests`() = runBlocking<Unit> {
        val summary = scanner.scan(CHAT_ID, "done") { _, _ -> }

        assertTrue(summary.done)
        assertTrue(gateway.searchRequests.isEmpty())
        assertTrue(gateway.historyRequests.isEmpty())
    }

    @Test
    fun `scanPage exposes the cursor that must be checkpointed`() = runBlocking<Unit> {
        gateway.historyMessages += listOf(
            message(5, caption("tx-5", "a".repeat(64))),
            message(4, caption("tx-4", "b".repeat(64))),
            message(3, caption("tx-3", "c".repeat(64))),
        )

        val page = scanner.scanPage(CHAT_ID, null)

        assertEquals(2, page.entries.size)
        assertEquals("search:4", page.nextCursor)
    }

    private fun caption(txId: String, sha256: String): String = CaptionV1Codec.encode(
        CaptionV1(
            txId = txId,
            blobSha256 = sha256,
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

    private fun message(id: Long, caption: String): TdMessage = TdMessage(
        messageId = id,
        dateEpochSeconds = 1_000 + id,
        sendingState = TdSendingState.Sent,
        caption = caption,
        document = TdDocument(
            fileName = "item-$id.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 1_024,
            fileUniqueId = "file-$id",
            thumbnail = TdThumbnail("thumb-$id", 4, 3),
        ),
    )

    private data class SearchRequest(val fromMessageId: Long)

    private companion object {
        const val CHAT_ID = 2L
    }
}
