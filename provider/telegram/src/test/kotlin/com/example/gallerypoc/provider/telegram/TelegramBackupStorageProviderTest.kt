package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.CancellationResult
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.UploadRequest
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.SizeLimits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertFailsWith

class TelegramBackupStorageProviderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val gateway = FakeTdGateway()
    private val provider = TelegramBackupStorageProvider(gateway, RemoteIndexScanner(gateway))

    @Test
    fun `exists batches ids in groups of at most one hundred`() = runBlocking<Unit> {
        gateway.historyMessages += (1L..150L).map { message(it) }
        val refs = (1L..150L).map { ref(it) } + ref(999)

        val result = provider.exists(refs)

        assertEquals(listOf(100, 51), gateway.messageBatchRequests.map { it.size })
        assertEquals(true, result[refs.first()])
        assertEquals(true, result[refs[149]])
        assertEquals(false, result[refs.last()])
        assertEquals(refs.size, result.size)
    }

    @Test
    fun `upload keeps the write-ahead tx and thumbnail dimensions`() = runBlocking<Unit> {
        val source = temporaryFolder.newFile("original.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val thumbnail = temporaryFolder.newFile("thumb.jpg").apply { writeBytes(byteArrayOf(4)) }

        val handle = provider.upload(
            UploadRequest(
                txId = "tx-1",
                blobSha256 = "a".repeat(64),
                source = source,
                sizeBytes = 3,
                mimeType = "image/jpeg",
                displayName = "IMG.jpg",
                caption = "#gv_v1 {}",
                thumbnail = thumbnail,
                thumbnailWidth = 320,
                thumbnailHeight = 240,
            ),
        )

        assertEquals("tx-1", handle.txId)
        val sent = gateway.sentRequests.single()
        assertEquals("tx-1", sent.clientTxId)
        assertEquals(thumbnail.absolutePath, sent.thumbnailPath)
        assertEquals(320, sent.thumbnailWidth)
        assertEquals(240, sent.thumbnailHeight)
    }

    @Test
    fun `upload rejects a file above the free account limit before sending`() = runBlocking<Unit> {
        val error = assertFailsWith<ProviderException> {
            provider.upload(
                UploadRequest(
                    txId = "tx-1",
                    blobSha256 = "a".repeat(64),
                    source = temporaryFolder.newFile("original.bin"),
                    sizeBytes = SizeLimits.FREE_MAX_BYTES + 1,
                    mimeType = "image/jpeg",
                    displayName = "IMG.jpg",
                    caption = "#gv_v1 {}",
                ),
            )
        }

        assertEquals(400, error.error.code)
        assertTrue(gateway.sentRequests.isEmpty())
    }

    @Test
    fun `pause-now confirms a pending send only after it is gone`() = runBlocking<Unit> {
        gateway.holdSends = true
        val source = temporaryFolder.newFile("original.bin").apply { writeBytes(byteArrayOf(1)) }
        provider.upload(
            UploadRequest(
                txId = "tx-1",
                blobSha256 = "a".repeat(64),
                source = source,
                sizeBytes = 1,
                mimeType = "image/jpeg",
                displayName = "IMG.jpg",
                caption = "#gv_v1 {}",
            ),
        )

        val result = provider.cancel("tx-1")

        assertEquals(CancellationResult.Confirmed, result)
        assertEquals(emptyList<String>(), gateway.pendingTxIds())
    }

    @Test
    fun `pause-now reports completion with the durable remote ref`() = runBlocking<Unit> {
        val source = temporaryFolder.newFile("original.bin").apply { writeBytes(byteArrayOf(1)) }
        provider.upload(
            UploadRequest(
                txId = "tx-1",
                blobSha256 = "a".repeat(64),
                source = source,
                sizeBytes = 1,
                mimeType = "image/jpeg",
                displayName = "IMG.jpg",
                caption = "#gv_v1 {}",
            ),
        )

        val result = provider.cancel("tx-1")

        assertTrue(result is CancellationResult.Completed)
        assertEquals("fake-file-1", (result as CancellationResult.Completed).remoteRef?.fileUniqueId)
    }

    private fun message(id: Long): TdMessage = TdMessage(
        messageId = id,
        dateEpochSeconds = 1_000 + id,
        sendingState = TdSendingState.Sent,
        caption = "#gv_v1 {}",
        document = TdDocument(
            fileName = "item-$id.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 1_024,
            fileUniqueId = "file-$id",
            thumbnail = TdThumbnail("thumb-$id", 4, 3),
        ),
    )

    private fun ref(id: Long) = RemoteRef(id, "file-$id", "thumb-$id")
}
