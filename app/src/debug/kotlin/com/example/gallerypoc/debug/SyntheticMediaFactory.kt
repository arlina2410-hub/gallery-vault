package com.example.gallerypoc.debug

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus

/**
 * Deterministic debug-only media rows for the 50,000-item stress dataset (P8).
 *
 * Rows live exclusively under [VOLUME_NAME], use IDs far outside real MediaStore ranges and map
 * `content_uri` to the `synthetic://` scheme served by the debug placeholder fetcher. They carry
 * `backup_intent = EXCLUDED`, no blob hash and `hash_status = NONE`, so nothing can upload them.
 */
object SyntheticMediaFactory {
    const val VOLUME_NAME: String = "debug_synthetic"
    const val DEFAULT_COUNT: Int = 50_000
    const val ID_BASE: Long = 9_000_000_000_000L
    const val SPAN_MS: Long = 4L * 365L * 24L * 60L * 60L * 1_000L
    const val BUCKET_COUNT: Int = 12
    const val FAVORITE_EVERY: Int = 17
    const val VIDEO_EVERY: Int = 7

    fun entity(index: Int, nowMs: Long, total: Int = DEFAULT_COUNT): LocalMediaEntity {
        require(index in 0 until total) { "index out of range" }
        require(total > 0) { "total must be positive" }
        val stepMs = SPAN_MS / (total - 1).coerceAtLeast(1)
        val sortTimeMs = nowMs - index.toLong() * stepMs
        val id = ID_BASE + index
        val mediaStoreId = id
        val isVideo = index % VIDEO_EVERY == 0
        val isFavorite = index % FAVORITE_EVERY == 0
        val bucketNumber = index % BUCKET_COUNT + 1
        val bucketSuffix = bucketNumber.toString().padStart(2, '0')
        val mediaType = if (isVideo) MediaType.VIDEO else MediaType.PHOTO
        val displayName = if (isVideo) {
            "synthetic_${index.toString().padStart(5, '0')}.mp4"
        } else {
            "synthetic_${index.toString().padStart(5, '0')}.jpg"
        }
        val width: Int
        val height: Int
        if (isVideo) {
            width = 1920
            height = 1080
        } else if (index % 2 == 0) {
            width = 4032
            height = 3024
        } else {
            width = 3024
            height = 4032
        }
        val durationMs = if (isVideo) (5L + index % 175L) * 1_000L else null
        val sizeBytes = if (isVideo) {
            12_000_000L + (index % 90L) * 1_000_000L
        } else {
            1_500_000L + (index % 37L) * 100_000L
        }
        val modifiedSec = sortTimeMs / 1_000L
        return LocalMediaEntity(
            volumeName = VOLUME_NAME,
            mediaStoreId = mediaStoreId,
            contentUri = "synthetic://media/$VOLUME_NAME/$id",
            relativePath = "Synthetic/Album-$bucketSuffix/",
            displayName = displayName,
            mimeType = if (isVideo) "video/mp4" else "image/jpeg",
            mediaType = mediaType,
            sizeBytes = sizeBytes,
            dateTakenMs = sortTimeMs,
            dateModifiedSec = modifiedSec,
            dateAddedSec = modifiedSec,
            generationModified = (index + 1).toLong(),
            sortTimeMs = sortTimeMs,
            width = width,
            height = height,
            durationMs = durationMs,
            bucketId = "synthetic-bucket-$bucketSuffix",
            bucketName = "Synthetic $bucketSuffix",
            isFavorite = isFavorite,
            blobSha256 = null,
            hashStatus = HashStatus.NONE,
            fingerprint = "synthetic:$index:$sortTimeMs",
            backupIntent = BackupIntent.EXCLUDED,
            sourceStatus = SourceStatus.PRESENT,
        )
    }
}
