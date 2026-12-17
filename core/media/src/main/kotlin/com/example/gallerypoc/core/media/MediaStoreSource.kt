package com.example.gallerypoc.core.media

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus

/** Media types indexed in Phase 1 (PRD §6.1). */
val INDEXED_MEDIA_TYPES: Set<MediaType> = setOf(MediaType.PHOTO, MediaType.VIDEO)

/** Access level granted for MediaStore reads (PRD §10.1, G3). */
enum class MediaAccess {
    /** Full read permission for every indexed media type. */
    FULL,

    /** Partial/selected access or only one media type granted: absent rows become NOT_VISIBLE. */
    PARTIAL,

    /** No media read permission: no query is attempted and existing rows become NOT_VISIBLE. */
    NONE,
}

fun interface MediaAccessProvider {
    fun currentAccess(): MediaAccess
}

/** One MediaStore image/video row mapped to the columns stored in `local_media`. */
data class MediaStoreItem(
    val volumeName: String,
    val mediaStoreId: Long,
    val contentUri: String,
    val relativePath: String,
    val displayName: String,
    val mimeType: String,
    val mediaType: MediaType,
    val sizeBytes: Long,
    val dateTakenMs: Long?,
    val dateModifiedSec: Long,
    /** MediaStore DATE_ADDED in seconds; defaults to modification time for older test fixtures. */
    val dateAddedSec: Long = dateModifiedSec,
    val generationModified: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long?,
    val bucketId: String,
    val bucketName: String,
) {
    /**
     * Sort-time definition (PRD §6.1, with zero capture dates treated as unavailable):
     * capture time when present and non-zero, otherwise date added into the collection,
     * otherwise file modification time. All values are UTC epoch milliseconds.
     */
    fun sortTimeMs(): Long =
        dateTakenMs?.takeIf { it > 0L }
            ?: dateAddedSec.takeIf { it > 0L }?.let { it * 1_000L }
            ?: (dateModifiedSec.coerceAtLeast(0L) * 1_000L)

    /**
     * Existing fingerprint definition: decimal `size|date_modified_seconds|generation`.
     * Unchanged fingerprints let later phases skip rehashing (PRD §6.1).
     */
    fun fingerprint(): String = "$sizeBytes|$dateModifiedSec|$generationModified"

    fun toEntity(): LocalMediaEntity = LocalMediaEntity(
        volumeName = volumeName,
        mediaStoreId = mediaStoreId,
        contentUri = contentUri,
        relativePath = relativePath,
        displayName = displayName,
        mimeType = mimeType,
        mediaType = mediaType,
        sizeBytes = sizeBytes,
        dateTakenMs = dateTakenMs,
        dateModifiedSec = dateModifiedSec,
        dateAddedSec = dateAddedSec,
        generationModified = generationModified,
        sortTimeMs = sortTimeMs(),
        width = width,
        height = height,
        durationMs = durationMs,
        bucketId = bucketId,
        bucketName = bucketName,
        // App/backup-owned columns only take these values on insert; targeted updates never
        // overwrite existing values.
        isFavorite = false,
        blobSha256 = null,
        hashStatus = HashStatus.NONE,
        fingerprint = fingerprint(),
        backupIntent = BackupIntent.DEFAULT,
        sourceStatus = SourceStatus.PRESENT,
    )
}

/**
 * Blocking MediaStore read seam. `:core:media` wraps calls in a `Dispatchers.IO` context so the
 * engine can be exercised with a plain fake in JVM tests; production uses
 * [AndroidMediaStoreSource].
 */
interface MediaStoreSource {
    /** True on API 30+ where `GENERATION_MODIFIED` and volume generations exist. */
    val supportsGeneration: Boolean

    /** Global `MediaStore.getVersion()` value; a change forces a full rescan. */
    fun mediaStoreVersion(): String

    /** Readable external volume names (for example `external_primary`). */
    fun volumeNames(): List<String>

    /** Full visible ID set for the volume under the current permission/selection grant. */
    fun visibleIds(volumeName: String, mediaTypes: Set<MediaType>): List<Long>

    /** Full-scan page, newest first by sort time. */
    fun queryNewestFirst(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem>

    /** API 30+ delta page: rows whose `GENERATION_MODIFIED` is greater than [sinceGeneration]. */
    fun queryModifiedSinceGeneration(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        sinceGeneration: Long,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem>

    /** API 29 delta page: rows whose `DATE_MODIFIED` is at or after [sinceDateSec]. */
    fun queryModifiedSinceDateSec(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        sinceDateSec: Long,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem>

    /** Resolve specific visible IDs, used to re-materialize newly granted or returning rows. */
    fun queryByIds(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        ids: List<Long>,
    ): List<MediaStoreItem>
}
