package com.example.gallerypoc.provider.telegram

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gallerypoc.core.backup.provider.ProviderEvent
import com.example.gallerypoc.core.backup.provider.UploadRequest
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented upload path against [FakeTdGateway]. Proves the update observer is subscribed
 * before the send so an early ack is matched by `client_tx_id` (PRD §8.2 step 4).
 */
@RunWith(AndroidJUnit4::class)
class TelegramUploadInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun earlyAckIsMatchedByClientTxId() = runBlocking {
        val gateway = FakeTdGateway()
        val provider = TelegramBackupStorageProvider(gateway, RemoteIndexScanner(gateway))
        val source = File(context.cacheDir, "upload-test.bin").apply {
            writeBytes(ByteArray(32) { it.toByte() })
        }

        val ack = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5_000) {
                provider.events.first { it is ProviderEvent.Acked } as ProviderEvent.Acked
            }
        }
        provider.upload(
            UploadRequest(
                txId = "tx-instrumented",
                blobSha256 = "c".repeat(64),
                source = source,
                sizeBytes = source.length(),
                mimeType = "application/octet-stream",
                displayName = "item.bin",
                caption = "#gv_v1 {}",
            ),
        )

        assertEquals("tx-instrumented", ack.await().txId)
        assertEquals(1, gateway.sentRequests.size)
        assertTrue(gateway.historyMessages.single().caption.startsWith("#gv_v1 "))
    }
}
