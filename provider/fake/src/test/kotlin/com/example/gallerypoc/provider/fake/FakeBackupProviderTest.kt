package com.example.gallerypoc.provider.fake

import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.ProviderEvent
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.backup.provider.UploadRequest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.system.measureTimeMillis
import kotlin.test.assertFailsWith

class FakeBackupProviderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `scripted flood wait emits a failed event with the server wait`() = runBlocking<Unit> {
        val behavior = FakeProviderBehavior().apply {
            failuresBeforeSuccess = 1
            failure = FakeFailure.FloodWait(30)
        }
        val provider = FakeBackupProvider(behavior)
        val nextEvent = async(start = CoroutineStart.UNDISPATCHED) { provider.events.first() }

        val error = assertFailsWith<ProviderException> { provider.upload(request()) }

        val failed = nextEvent.await() as ProviderEvent.Failed
        assertEquals(429, error.error.code)
        assertEquals("FLOOD_WAIT_30", failed.error.message)
        assertFalse(provider.findByTx(TX, sinceMs = 0) is RemoteLookup.Found)
        assertEquals(0, behavior.failuresBeforeSuccess)
    }

    @Test
    fun `held sends survive a restart when TDLib resumes them`() = runBlocking<Unit> {
        val provider = FakeBackupProvider(FakeProviderBehavior().apply { holdSends = true })

        provider.upload(request())
        assertFalse(provider.findByTx(TX, sinceMs = 0) is RemoteLookup.Found)

        provider.simulateRestart()

        assertTrue(provider.findByTx(TX, sinceMs = 0) is RemoteLookup.Found)
    }

    @Test
    fun `held sends are lost on restart when TDLib does not resume them`() = runBlocking<Unit> {
        val behavior = FakeProviderBehavior().apply {
            holdSends = true
            resumePendingSendsAfterRestart = false
        }
        val provider = FakeBackupProvider(behavior)

        provider.upload(request())
        provider.simulateRestart()

        assertFalse(provider.findByTx(TX, sinceMs = 0) is RemoteLookup.Found)
    }

    @Test
    fun `upload delay is honored`() = runBlocking<Unit> {
        val provider = FakeBackupProvider(FakeProviderBehavior().apply { uploadDelayMs = 50 })

        val elapsed = measureTimeMillis { provider.upload(request()) }

        assertTrue("upload returned after ${elapsed}ms", elapsed >= 45)
    }

    private fun request(): UploadRequest {
        val file = temporaryFolder.newFile().apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val caption = CaptionV1Codec.encode(
            CaptionV1(
                txId = TX,
                blobSha256 = SHA,
                sizeBytes = file.length(),
                timestampMs = 1_796_806_800_000,
                width = 2,
                height = 2,
                durationMs = null,
                mimeType = "image/jpeg",
                album = null,
                displayName = "a.jpg",
            ),
        )
        return UploadRequest(
            txId = TX,
            blobSha256 = SHA,
            source = file,
            sizeBytes = file.length(),
            mimeType = "image/jpeg",
            displayName = "a.jpg",
            caption = caption,
        )
    }

    private companion object {
        private const val TX = "fake-tx"
        private const val SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    }
}
