package com.example.gallerypoc.core.model

/**
 * Durable remote coordinates of a backed-up blob (PRD §6.4, §8.5). TDLib `file.id` is local to
 * one TDLib database and MUST NOT be persisted (G22); only these stable values are.
 */
data class RemoteRef(
    val messageId: Long,
    val fileUniqueId: String?,
    val thumbUniqueId: String?,
)

/** One parsed entry of the remote index (PRD §8.5). Applied per target by the database layer. */
data class RemoteIndexEntry(
    val blobSha256: String,
    val sizeBytes: Long,
    val mimeType: String,
    val remoteRef: RemoteRef,
)
