package com.example.gallerypoc.core.media

import android.content.Context
import android.net.Uri
import com.example.gallerypoc.core.database.BackupTransactions
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.StageOutcome
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.core.model.UploadStager
import java.io.File

/**
 * Android implementation of the upload staging seam (PRD §8.2 steps 1–2). It streams the stored
 * `content://` source, verifies the staged hash and generates the JPEG thumbnail.
 */
class MediaUploadStager(
    context: Context,
    private val database: GalleryDatabase,
    stagingDir: File = File(context.filesDir, "staging"),
    private val thumbnailDir: File = File(context.cacheDir, "thumbnails"),
    clock: Clock = SystemClock,
) : UploadStager {
    private val appContext = context.applicationContext
    private val stagingManager = StagingManager(stagingDir)
    private val thumbnailGenerator = ThumbnailGenerator(appContext, thumbnailDir)
    private val transactions = BackupTransactions(database, clock)

    override suspend fun stage(blobSha256: String): StageOutcome {
        val media = database.localMediaDao().findFirstByBlob(blobSha256)
            ?: return StageOutcome.SourceMissing
        val uri = Uri.parse(media.contentUri)
        val source = ContentUriSource(appContext.contentResolver, uri)
        return when (val result = stagingManager.stage(source, blobSha256)) {
            is StagingResult.Staged -> {
                val thumbnail = thumbnailGenerator.generate(uri, media.mediaType)
                val ready = thumbnail as? ThumbnailResult.Success
                StageOutcome.Ready(
                    file = result.file,
                    sha256 = result.sha256,
                    sizeBytes = result.sizeBytes,
                    mimeType = media.mimeType,
                    displayName = media.displayName,
                    timestampMs = media.sortTimeMs,
                    width = media.width,
                    height = media.height,
                    durationMs = media.durationMs,
                    album = media.bucketName,
                    thumbnail = ready?.thumbnail?.file,
                    thumbnailWidth = ready?.thumbnail?.width ?: 0,
                    thumbnailHeight = ready?.thumbnail?.height ?: 0,
                )
            }
            StagingResult.SourceChanged -> {
                transactions.markLocalSourceModified(media.volumeName, media.mediaStoreId)
                StageOutcome.SourceChanged
            }
            is StagingResult.LowStorage -> StageOutcome.LowStorage
            is StagingResult.Failed -> StageOutcome.Failed(result.reason)
        }
    }

    override fun cleanup(file: File) {
        if (stagingManager.cleanup(file)) return
        val root = runCatching { thumbnailDir.canonicalFile }.getOrNull() ?: return
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return
        if (target.parentFile == root) target.delete()
    }
}
