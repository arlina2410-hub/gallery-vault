package com.example.gallerypoc.feature.gallery.viewer

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import java.util.Locale

/**
 * A photo or video opened by another app through ACTION_VIEW. Only the temporary URI grant is
 * used; nothing is added to Room and nothing outlives this viewer session.
 */
data class ExternalViewRequest(
    val uri: String,
    val mimeType: String,
    val mediaType: MediaType,
) {
    /** Synthetic entity so the viewer pages can reuse the local media model without persistence. */
    fun toEntity(): LocalMediaEntity = LocalMediaEntity(
        volumeName = EXTERNAL_VOLUME,
        mediaStoreId = uri.hashCode().toLong(),
        contentUri = uri,
        relativePath = "",
        displayName = "",
        mimeType = mimeType,
        mediaType = mediaType,
        sizeBytes = 0L,
        dateModifiedSec = 0L,
        generationModified = 0L,
        sortTimeMs = 0L,
        bucketId = EXTERNAL_BUCKET,
        bucketName = "",
        hashStatus = HashStatus.NONE,
        fingerprint = "",
        backupIntent = BackupIntent.DEFAULT,
        sourceStatus = SourceStatus.PRESENT,
    )

    private companion object {
        const val EXTERNAL_VOLUME = "external"
        const val EXTERNAL_BUCKET = "external"
    }
}

/** Pure parsing policy for ACTION_VIEW intents, testable without Android framework types. */
object ExternalViewPolicy {
    const val ACTION_VIEW: String = "android.intent.action.VIEW"
    private const val MIME_IMAGE_PREFIX = "image/"
    private const val MIME_VIDEO_PREFIX = "video/"

    fun parse(action: String?, uri: String?, mimeType: String?): ExternalViewRequest? {
        if (action != ACTION_VIEW) return null
        val rawUri = uri?.trim().orEmpty()
        if (rawUri.isEmpty()) return null
        val type = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val mediaType = when {
            type.startsWith(MIME_IMAGE_PREFIX) -> MediaType.PHOTO
            type.startsWith(MIME_VIDEO_PREFIX) -> MediaType.VIDEO
            else -> return null
        }
        return ExternalViewRequest(uri = rawUri, mimeType = type, mediaType = mediaType)
    }
}
