package com.example.gallerypoc.core.media

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.example.gallerypoc.core.database.BackupTransactions
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.entity.ContentBlobEntity
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Photo Picker harness path (PRD §10.1): hash the picked item without a storage permission,
 * create/reuse its `content_blobs` row and local row, then enqueue a `QUEUED` backup record
 * (PRD §6.2, §6.8). The local row is what lets the upload engine re-open the source later.
 */
class PickedMediaEnqueuer(
    private val contentResolver: ContentResolver,
    private val database: GalleryDatabase,
    private val clock: Clock,
) {
    suspend fun enqueue(uri: Uri, targetId: String): EnqueueOutcome = withContext(Dispatchers.IO) {
        val source = ContentUriSource(contentResolver, uri)
        val before = source.snapshot()
        val hashed = try {
            contentResolver.openInputStream(uri)?.use(StreamingSha256::hashWithSize)
                ?: return@withContext EnqueueOutcome.Failed("Selected file could not be opened.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withContext EnqueueOutcome.Failed("Selected file could not be read.")
        }
        val after = source.snapshot()
        val sizeChanged = before.sizeBytes >= 0 && before.sizeBytes != hashed.bytes
        if (before != after || sizeChanged) {
            return@withContext EnqueueOutcome.Failed("Selected file changed while it was read.")
        }

        val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
        val media = LocalMediaEntity(
            volumeName = PICKER_VOLUME,
            mediaStoreId = hashed.sha256.take(16).toLong(16),
            contentUri = uri.toString(),
            relativePath = "Picker/",
            displayName = displayName(uri, hashed.sha256),
            mimeType = mimeType,
            mediaType = if (mimeType.startsWith("video/")) MediaType.VIDEO else MediaType.PHOTO,
            sizeBytes = hashed.bytes,
            dateModifiedSec = before.dateModifiedSec,
            generationModified = before.generationModified,
            sortTimeMs = clock.nowMs(),
            bucketId = PICKER_VOLUME,
            bucketName = PICKER_VOLUME,
            blobSha256 = hashed.sha256,
            hashStatus = HashStatus.DONE,
            fingerprint = "${before.sizeBytes}|${before.dateModifiedSec}|${before.generationModified}",
            backupIntent = BackupIntent.WANT,
            sourceStatus = SourceStatus.PRESENT,
        )
        val recordId = BackupTransactions(database, clock).enqueueBackup(
            blob = ContentBlobEntity(
                sha256 = hashed.sha256,
                sizeBytes = hashed.bytes,
                mimeType = mimeType,
                firstSeenAtMs = clock.nowMs(),
            ),
            media = media,
            targetId = targetId,
        )
        EnqueueOutcome.Queued(
            sha256 = hashed.sha256,
            sizeBytes = hashed.bytes,
            newRecord = recordId != null,
        )
    }

    private fun displayName(uri: Uri, sha256: String): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0 && !cursor.isNull(index)) return cursor.getString(index)
                    }
                }
        } catch (_: Exception) {
            // Fall back to a stable non-PII name.
        }
        return "picked-${sha256.take(8)}"
    }

    private companion object {
        const val PICKER_VOLUME = "picker"
    }
}

sealed interface EnqueueOutcome {
    data class Queued(
        val sha256: String,
        val sizeBytes: Long,
        /** False when the same (target, blob) record already existed. */
        val newRecord: Boolean,
    ) : EnqueueOutcome

    /** Sanitized reason; never contains a URI, path or file name. */
    data class Failed(val reason: String) : EnqueueOutcome
}
