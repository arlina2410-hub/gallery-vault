package com.example.gallerypoc.provider.telegram

/** TDLib sending state, reduced to what reconciliation needs (PRD §8.6 step 2). */
internal sealed interface TdSendingState {
    data object Sent : TdSendingState

    data object Pending : TdSendingState

    data class Failed(val retryAfterSeconds: Double = 0.0) : TdSendingState
}

/** Provider-neutral view of one TDLib message; no `org.drinkless` type escapes the gateway. */
internal data class TdMessage(
    val messageId: Long,
    val dateEpochSeconds: Long,
    val sendingState: TdSendingState,
    val caption: String,
    val document: TdDocument?,
)

internal data class TdDocument(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val fileUniqueId: String?,
    val thumbnail: TdThumbnail?,
)

internal data class TdThumbnail(
    val fileUniqueId: String?,
    val width: Int,
    val height: Int,
)

internal data class TdMessagePage(
    val messages: List<TdMessage>,
    val nextFromMessageId: Long,
)
