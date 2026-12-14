package com.example.gallerypoc.core.model

import java.io.File

/**
 * Staging seam (PRD §8.2 steps 1–2). `:core:backup` owns the pipeline; `:core:media` implements
 * the Android copy and JPEG thumbnail behind this interface. It lives in `:core:model` so neither
 * module depends on the other.
 */
interface UploadStager {
    suspend fun stage(blobSha256: String): StageOutcome

    /** Deletes one staged original or thumbnail; ignores files outside the staging area. */
    fun cleanup(file: File)
}

sealed interface StageOutcome {
    data class Ready(
        val file: File,
        val sha256: String,
        val sizeBytes: Long,
        val mimeType: String,
        val displayName: String,
        val timestampMs: Long,
        val width: Int,
        val height: Int,
        val durationMs: Long?,
        val album: String?,
        val thumbnail: File?,
        val thumbnailWidth: Int,
        val thumbnailHeight: Int,
    ) : StageOutcome

    /** No `local_media` row still links the blob to a readable source. */
    data object SourceMissing : StageOutcome

    /** The source changed while copying; the record goes back to QUEUED for a rehash. */
    data object SourceChanged : StageOutcome

    data object LowStorage : StageOutcome

    data class Failed(val reason: String) : StageOutcome
}
