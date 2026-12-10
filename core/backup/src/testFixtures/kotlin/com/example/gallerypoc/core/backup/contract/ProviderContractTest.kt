package com.example.gallerypoc.core.backup.contract

import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.BackupStorageProvider
import com.example.gallerypoc.core.backup.provider.BackupTarget
import com.example.gallerypoc.core.backup.provider.DestinationResult
import com.example.gallerypoc.core.backup.provider.ProviderEvent
import com.example.gallerypoc.core.backup.provider.RemoteEntry
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.backup.provider.UploadRequest
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Provider-neutral contract suite (PRD §4.4). Every [BackupStorageProvider] implementation runs
 * it; providers that cannot satisfy a semantic are broken, not "different".
 */
abstract class ProviderContractTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var provider: BackupStorageProvider

    /** A fresh provider per test. Tests must not share remote state. */
    protected abstract fun createProvider(): BackupStorageProvider

    @Before
    fun setUpProvider() {
        provider = createProvider()
    }

    @Test
    fun capabilitiesAreUsable() {
        assertTrue(provider.capabilities.maxFileBytes > 0)
    }

    @Test
    fun authStateIsExposed() {
        assertNotNull(provider.authState.value)
    }

    @Test
    fun resolveDestinationIsAvailable() = runBlocking<Unit> {
        val result = provider.resolveDestination(BackupTarget(TARGET_ID, DestinationType.SAVED_MESSAGES))
        assertTrue("Expected Available, got $result", result is DestinationResult.Available)
    }

    @Test
    fun uploadIsAckedAndFindable() = runBlocking<Unit> {
        val file = writeFile("photo.jpg", CONTENT)
        // UNDISPATCHED so the SharedFlow subscription exists before upload emits (no replay assumed).
        val ackDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(EVENT_TIMEOUT_MS) {
                provider.events.filterIsInstance<ProviderEvent.Acked>().first { it.txId == TRANSIENT_TX }
            }
        }
        val handle = provider.upload(uploadRequest(TRANSIENT_TX, file))
        assertEquals(TRANSIENT_TX, handle.txId)

        val ack = ackDeferred.await()
        val found = provider.findByTx(TRANSIENT_TX, sinceMs = 0)
        assertTrue("Expected Found, got $found", found is RemoteLookup.Found)
        val entry = (found as RemoteLookup.Found).entry
        assertEquals(TEST_SHA256, entry.caption.blobSha256)
        assertEquals(ack.remoteRef, entry.remoteRef)
    }

    @Test
    fun duplicateUploadKeepsOneRemoteItem() = runBlocking<Unit> {
        val file = writeFile("duplicate.jpg", CONTENT)
        val first = provider.upload(uploadRequest(DUPLICATE_TX, file))
        val second = provider.upload(uploadRequest(DUPLICATE_TX, file))
        assertEquals(first.txId, second.txId)

        val firstLookup = provider.findByTx(DUPLICATE_TX, sinceMs = 0) as RemoteLookup.Found
        val secondLookup = provider.findByTx(DUPLICATE_TX, sinceMs = 0) as RemoteLookup.Found
        assertEquals(firstLookup.entry.remoteRef, secondLookup.entry.remoteRef)
    }

    @Test
    fun scanIndexPagesThroughUploadedEntries() = runBlocking<Unit> {
        val first = writeFile("first.jpg", CONTENT)
        val second = writeFile("second.jpg", CONTENT)
        provider.upload(uploadRequest(SCAN_TX_A, first))
        provider.upload(uploadRequest(SCAN_TX_B, second))

        val entries = mutableListOf<RemoteEntry>()
        var cursor: String? = null
        var pages = 0
        while (true) {
            check(++pages <= MAX_SCAN_PAGES) { "scanIndex did not terminate" }
            val result = provider.scanIndex(cursor) { entries += it }
            assertTrue(result.skippedMalformed >= 0)
            if (result.done) break
            cursor = result.nextCursor
        }

        assertEquals(setOf(SCAN_TX_A, SCAN_TX_B), entries.map { it.caption.txId }.toSet())
    }

    @Test
    fun downloadRoundTripsBytesAndReportsProgress() = runBlocking<Unit> {
        val file = writeFile("download.jpg", CONTENT)
        provider.upload(uploadRequest(DOWNLOAD_TX, file))
        val ref = (provider.findByTx(DOWNLOAD_TX, sinceMs = 0) as RemoteLookup.Found).entry.remoteRef

        val destination = temporaryFolder.newFile("restored.jpg")
        var lastProgress = -1L
        provider.download(ref, destination) { lastProgress = it }

        assertArrayEquals(CONTENT, destination.readBytes())
        assertEquals(CONTENT.size.toLong(), lastProgress)
    }

    @Test
    fun downloadThumbnailWritesThumbnail() = runBlocking<Unit> {
        assumeTrue("Provider has no native thumbnails", provider.capabilities.nativeThumbnails)
        val file = writeFile("with-thumb.jpg", CONTENT)
        val thumbnail = writeFile("thumb.jpg", THUMBNAIL)
        provider.upload(uploadRequest(WITH_THUMB_TX, file, thumbnail))
        val ref = (provider.findByTx(WITH_THUMB_TX, sinceMs = 0) as RemoteLookup.Found).entry.remoteRef

        val destination = temporaryFolder.newFile("downloaded-thumb.jpg")
        provider.downloadThumbnail(ref, destination)

        assertArrayEquals(THUMBNAIL, destination.readBytes())
    }

    @Test
    fun existsReportsKnownAndUnknownRefs() = runBlocking<Unit> {
        val file = writeFile("exists.jpg", CONTENT)
        provider.upload(uploadRequest(EXISTS_TX, file))
        val ref = (provider.findByTx(EXISTS_TX, sinceMs = 0) as RemoteLookup.Found).entry.remoteRef
        val unknown = RemoteRef(messageId = Long.MAX_VALUE, fileUniqueId = null, thumbUniqueId = null)

        val result = provider.exists(listOf(ref, unknown))

        assertEquals(mapOf(ref to true, unknown to false), result)
    }

    @Test
    fun cancelOfUnknownTxIsSafe() = runBlocking<Unit> {
        provider.cancel("unknown-tx")
        assertFalse(provider.findByTx("unknown-tx", sinceMs = 0) is RemoteLookup.Found)
    }

    private fun writeFile(name: String, bytes: ByteArray): File =
        temporaryFolder.newFile(name).apply { writeBytes(bytes) }

    private fun uploadRequest(txId: String, file: File, thumbnail: File? = null): UploadRequest {
        val caption = CaptionV1Codec.encode(
            CaptionV1(
                txId = txId,
                blobSha256 = TEST_SHA256,
                sizeBytes = file.length(),
                timestampMs = FIXED_TIME_MS,
                width = 4,
                height = 3,
                durationMs = null,
                mimeType = "image/jpeg",
                album = "Camera",
                displayName = file.name,
            ),
        )
        return UploadRequest(
            txId = txId,
            blobSha256 = TEST_SHA256,
            source = file,
            sizeBytes = file.length(),
            mimeType = "image/jpeg",
            displayName = file.name,
            caption = caption,
            thumbnail = thumbnail,
        )
    }

    private companion object {
        private const val TARGET_ID = "contract-target"
        private const val TRANSIENT_TX = "contract-ack"
        private const val DUPLICATE_TX = "contract-duplicate"
        private const val SCAN_TX_A = "contract-scan-a"
        private const val SCAN_TX_B = "contract-scan-b"
        private const val DOWNLOAD_TX = "contract-download"
        private const val WITH_THUMB_TX = "contract-thumb"
        private const val EXISTS_TX = "contract-exists"
        private const val EVENT_TIMEOUT_MS = 5_000L
        private const val MAX_SCAN_PAGES = 100
        private const val FIXED_TIME_MS = 1_796_806_800_000L
        private const val TEST_SHA256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        private val CONTENT = ByteArray(4_096) { (it % 251).toByte() }
        private val THUMBNAIL = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
    }
}
