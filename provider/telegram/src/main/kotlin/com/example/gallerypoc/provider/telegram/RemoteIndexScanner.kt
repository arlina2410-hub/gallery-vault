package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.codec.CaptionCodec
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.RemoteEntry
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.CancellationException

/**
 * Pages the destination chat and turns `#gv_v1` captions into remote-index entries (PRD §8.5).
 *
 * Search is attempted first because the server can filter documents by the caption tag. If search
 * is unsupported or empty on the first page, the scanner falls back to paged `getChatHistory`.
 * The caller persists the cursor returned for every page (the same transaction that applies the
 * entries), so a failed or killed scan resumes instead of starting over.
 */
internal class RemoteIndexScanner(
    private val gateway: TdGateway,
    private val codec: CaptionCodec = CaptionV1Codec,
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
) {
    suspend fun scan(
        chatId: Long,
        startCursor: String?,
        onPage: suspend (entries: List<RemoteEntry>, nextCursor: String) -> Unit,
    ): RemoteIndexScanSummary {
        if (parseCursor(startCursor) == Cursor.Done) {
            return RemoteIndexScanSummary(0, 0, 0, CURSOR_DONE)
        }
        var pages = 0
        var entries = 0
        var skipped = 0
        var cursor = startCursor
        while (true) {
            val page = scanPage(chatId, cursor)
            onPage(page.entries, page.nextCursor)
            pages += 1
            entries += page.entries.size
            skipped += page.skippedMalformed
            if (page.nextCursor == CURSOR_DONE) {
                return RemoteIndexScanSummary(pages, entries, skipped, CURSOR_DONE)
            }
            cursor = page.nextCursor
        }
    }

    /** Executes exactly one page so the caller can checkpoint its cursor transactionally. */
    suspend fun scanPage(chatId: Long, startCursor: String?): RemoteIndexPage {
        var cursor = parseCursor(startCursor)
        while (true) {
            val page = when (cursor) {
                is Cursor.Search -> try {
                    gateway.searchChatMessages(chatId, QUERY, cursor.fromMessageId, pageSize)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: ProviderException) {
                    cursor = Cursor.History(0)
                    continue
                }

                is Cursor.History -> gateway.getChatHistory(chatId, cursor.fromMessageId, pageSize)
                Cursor.Done -> return RemoteIndexPage(emptyList(), CURSOR_DONE, 0)
            }

            if (cursor is Cursor.Search && page.messages.isEmpty() && page.nextFromMessageId == 0L) {
                cursor = Cursor.History(0)
                continue
            }

            var skipped = 0
            val parsed = buildList {
                for (message in page.messages) {
                    val entry = message.toEntry()
                    if (entry == null) {
                        skipped++
                    } else {
                        add(entry)
                    }
                }
            }
            val next = when {
                page.nextFromMessageId == 0L -> CURSOR_DONE
                page.messages.isEmpty() -> CURSOR_DONE
                page.nextFromMessageId == cursor.fromMessageId() -> CURSOR_DONE
                cursor is Cursor.Search -> searchCursor(page.nextFromMessageId)
                else -> historyCursor(page.nextFromMessageId)
            }
            return RemoteIndexPage(parsed, next, skipped)
        }
    }

    private fun TdMessage.toEntry(): RemoteEntry? {
        val document = document ?: return null
        val caption = codec.decode(caption) ?: return null
        return RemoteEntry(
            remoteRef = RemoteRef(
                messageId = messageId,
                fileUniqueId = document.fileUniqueId,
                thumbUniqueId = document.thumbnail?.fileUniqueId,
            ),
            caption = caption,
        )
    }

    private sealed interface Cursor {
        fun fromMessageId(): Long

        data class Search(val fromMessageId: Long) : Cursor {
            override fun fromMessageId(): Long = fromMessageId
        }

        data class History(val fromMessageId: Long) : Cursor {
            override fun fromMessageId(): Long = fromMessageId
        }

        data object Done : Cursor {
            override fun fromMessageId(): Long = 0
        }
    }

    private companion object {
        const val DEFAULT_PAGE_SIZE = 100
        const val QUERY = "#gv_v"
        const val CURSOR_DONE = "done"
        const val SEARCH_PREFIX = "search:"
        const val HISTORY_PREFIX = "history:"

        fun searchCursor(fromMessageId: Long): String = "$SEARCH_PREFIX$fromMessageId"

        fun historyCursor(fromMessageId: Long): String = "$HISTORY_PREFIX$fromMessageId"

        fun parseCursor(raw: String?): Cursor = when {
            raw == null -> Cursor.Search(0)
            raw == CURSOR_DONE -> Cursor.Done
            raw.startsWith(SEARCH_PREFIX) -> Cursor.Search(raw.removePrefix(SEARCH_PREFIX).toLongOrNull() ?: 0)
            raw.startsWith(HISTORY_PREFIX) -> Cursor.History(raw.removePrefix(HISTORY_PREFIX).toLongOrNull() ?: 0)
            else -> Cursor.Search(0)
        }
    }
}

/** One scanned page plus the cursor that must be committed with its entries. */
data class RemoteIndexPage(
    val entries: List<RemoteEntry>,
    val nextCursor: String,
    val skippedMalformed: Int,
)

data class RemoteIndexScanSummary(
    val pages: Int,
    val entries: Int,
    val skippedMalformed: Int,
    val cursor: String,
) {
    val done: Boolean get() = cursor == "done"
}
