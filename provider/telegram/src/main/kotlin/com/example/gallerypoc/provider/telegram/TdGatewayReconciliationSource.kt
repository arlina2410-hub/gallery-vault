package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.PendingSend
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.ReconciliationSource
import com.example.gallerypoc.core.backup.provider.RemoteEntry
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.SystemClock

/**
 * PRD §8.5/§8.6 reconciliation over [TdGateway]. Search is tried first; because server search can
 * lag, a search miss always falls through to a bounded chat-history window before `NotFound` is
 * believed. Only messages carrying a parseable `#gv_v1` caption with the exact `tx` count.
 */
internal class TdGatewayReconciliationSource(
    private val gateway: TdGateway,
    private val chatId: () -> Long?,
    private val clock: Clock = SystemClock,
) : ReconciliationSource {
    override suspend fun findByTx(txId: String, sinceMs: Long): RemoteLookup {
        val chat = chatId() ?: return unknown()
        val sinceEpochSeconds = sinceMs / 1_000

        try {
            var page = gateway.searchChatMessages(chat, txId, fromMessageId = 0, limit = PAGE_SIZE)
            var pages = 0
            while (pages++ < MAX_PAGES) {
                page.messages.firstOrNull { it.matches(txId, sinceEpochSeconds) }?.let {
                    return RemoteLookup.Found(it.toEntry())
                }
                val next = page.nextFromMessageId
                if (next == 0L) break
                page = gateway.searchChatMessages(chat, txId, next, PAGE_SIZE)
            }
        } catch (_: ProviderException) {
            // Search is best effort; the history window below is authoritative.
        }

        return historyLookup(chat, txId, sinceEpochSeconds)
    }

    override suspend fun pendingSends(): List<PendingSend> {
        val chat = chatId() ?: return emptyList()
        val oldest = (clock.nowMs() - PENDING_WINDOW_MS) / 1_000
        val pending = mutableListOf<PendingSend>()
        var from = 0L
        repeat(MAX_PAGES) {
            val page = gateway.getChatHistory(chat, from, PAGE_SIZE, onlyLocal = true)
            if (page.messages.isEmpty()) return pending
            for (message in page.messages) {
                if (message.sendingState is TdSendingState.Sent) continue
                val txId = message.captionTxId() ?: continue
                pending += PendingSend(
                    txId = txId,
                    pendingId = message.messageId,
                    failed = message.sendingState is TdSendingState.Failed,
                )
            }
            if (page.messages.last().dateEpochSeconds < oldest) return pending
            from = page.messages.last().messageId
            if (from == 0L) return pending
        }
        return pending
    }

    override suspend fun deletePendingSend(txId: String): Boolean {
        val chat = chatId() ?: return false
        val pending = pendingSends().filter { it.txId == txId && it.pendingId != null }
        if (pending.isEmpty()) return false
        gateway.deleteMessages(chat, pending.mapNotNull { it.pendingId })
        return true
    }

    /** Debug/harness: one count per `blob_sha256` found in the destination chat. */
    suspend fun countBySha256(): Map<String, Int> {
        val chat = chatId() ?: return emptyMap()
        val counts = HashMap<String, Int>()
        var from = 0L
        repeat(MAX_INDEX_PAGES) {
            val page = gateway.getChatHistory(chat, from, PAGE_SIZE, onlyLocal = false)
            if (page.messages.isEmpty()) return counts
            for (message in page.messages) {
                if (message.sendingState !is TdSendingState.Sent) continue
                val sha = message.captionSha256() ?: continue
                counts[sha] = (counts[sha] ?: 0) + 1
            }
            val next = page.messages.last().messageId
            if (next == 0L || next == from) return counts
            from = next
        }
        return counts
    }

    private suspend fun historyLookup(
        chat: Long,
        txId: String,
        sinceEpochSeconds: Long,
    ): RemoteLookup {
        var from = 0L
        repeat(MAX_PAGES) {
            val page = try {
                gateway.getChatHistory(chat, from, PAGE_SIZE, onlyLocal = false)
            } catch (_: ProviderException) {
                return unknown()
            }
            if (page.messages.isEmpty()) return RemoteLookup.NotFound
            for (message in page.messages) {
                if (message.dateEpochSeconds < sinceEpochSeconds) return RemoteLookup.NotFound
                if (message.matches(txId, sinceEpochSeconds)) {
                    return RemoteLookup.Found(message.toEntry())
                }
            }
            val next = page.messages.last().messageId
            if (next == 0L || next == from) return RemoteLookup.NotFound
            from = next
        }
        return RemoteLookup.NotFound
    }

    private fun TdMessage.matches(txId: String, sinceEpochSeconds: Long): Boolean =
        sendingState is TdSendingState.Sent &&
            dateEpochSeconds >= sinceEpochSeconds &&
            captionTxId() == txId

    private fun TdMessage.captionTxId(): String? = CaptionV1Codec.decode(caption)?.txId

    private fun TdMessage.captionSha256(): String? = CaptionV1Codec.decode(caption)?.blobSha256

    private fun TdMessage.toEntry(): RemoteEntry {
        val parsed = CaptionV1Codec.decode(caption)
            ?: throw IllegalArgumentException("captioned message required")
        val document = document
            ?: throw IllegalArgumentException("document message required")
        return RemoteEntry(
            remoteRef = RemoteRef(
                messageId = messageId,
                fileUniqueId = document.fileUniqueId,
                thumbUniqueId = document.thumbnail?.fileUniqueId,
            ),
            caption = parsed,
        )
    }

    private fun unknown(): RemoteLookup.Unknown = RemoteLookup.Unknown(
        ProviderError(null, "remote lookup unavailable", ProviderErrorKind.NETWORK),
    )

    private companion object {
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 10
        const val MAX_INDEX_PAGES = 10_000
        const val PENDING_WINDOW_MS = 7L * 24 * 60 * 60 * 1000
    }
}
