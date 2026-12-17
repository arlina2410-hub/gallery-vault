package com.example.gallerypoc.feature.gallery.thumbnails

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.Dimension
import coil3.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest

/**
 * Request data for one MediaStore thumbnail. The cache key carries the primary-key volume/id and
 * the modification generation/date so edits invalidate the cached bitmap; no paths or names.
 */
data class MediaThumbnailRequest(
    val volumeName: String,
    val mediaStoreId: Long,
    val contentUri: String,
    val generationModified: Long,
    val dateModifiedSec: Long,
)

internal fun thumbnailCacheKey(request: MediaThumbnailRequest): String =
    "media-thumbnail:${request.volumeName}:${request.mediaStoreId}:" +
        "${request.generationModified}:${request.dateModifiedSec}"

internal fun thumbnailMemoryCacheKey(request: MediaThumbnailRequest, sizePx: Int): String =
    "${thumbnailCacheKey(request)}:$sizePx"

/**
 * Coil's disk LRU only accepts `[a-z0-9_-]{1,120}` keys. Hash the identity+generation+size key
 * so the on-disk name stays legal, fixed length and free of any readable media details.
 */
internal fun thumbnailDiskCacheKey(request: MediaThumbnailRequest, sizePx: Int): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(thumbnailMemoryCacheKey(request, sizePx).toByteArray(Charsets.UTF_8))
    val hex = CharArray(digest.size * 2)
    val digits = "0123456789abcdef"
    digest.forEachIndexed { index, byte ->
        val value = byte.toInt() and 0xFF
        hex[index * 2] = digits[value ushr 4]
        hex[index * 2 + 1] = digits[value and 0x0F]
    }
    return "thumb-" + String(hex)
}

class MediaThumbnailKeyer : Keyer<MediaThumbnailRequest> {
    override fun key(data: MediaThumbnailRequest, options: Options): String =
        thumbnailMemoryCacheKey(data, requestedThumbnailPx(options.size))
}

/**
 * Coil fetcher backed by `ContentResolver.loadThumbnail` (available from Android 10 / minSdk 29).
 *
 * Coil 3 leaves disk caching to fetchers, so this fetcher uses the loader's RAM-sized
 * [DiskCache] directly with [thumbnailDiskCacheKey]; memory caching is handled by Coil via
 * [MediaThumbnailKeyer]. Both keys include the MediaStore identity and modification generation.
 */
class MediaThumbnailFetcher(
    private val contentResolver: ContentResolver,
    private val diskCache: DiskCache?,
    private val request: MediaThumbnailRequest,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val sizePx = requestedThumbnailPx(options.size)
        val diskKey = thumbnailDiskCacheKey(request, sizePx)
        readDiskThumbnail(diskCache, diskKey)?.let { cached ->
            return@withContext ImageFetchResult(
                image = cached.asImage(),
                isSampled = true,
                dataSource = DataSource.DISK,
            )
        }
        val bitmap: Bitmap = try {
            contentResolver.loadThumbnail(
                Uri.parse(request.contentUri),
                android.util.Size(sizePx, sizePx),
                null,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } ?: throw IOException("Thumbnail unavailable")
        writeDiskThumbnail(diskCache, diskKey, bitmap)
        ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val contentResolver: ContentResolver) :
        Fetcher.Factory<MediaThumbnailRequest> {
        override fun create(
            data: MediaThumbnailRequest,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = MediaThumbnailFetcher(contentResolver, imageLoader.diskCache, data, options)
    }
}

private fun readDiskThumbnail(diskCache: DiskCache?, key: String): Bitmap? {
    val snapshot = try {
        diskCache?.openSnapshot(key)
    } catch (_: Exception) {
        null
    } ?: return null
    val bitmap = try {
        BitmapFactory.decodeFile(snapshot.data.toFile().absolutePath)
    } catch (_: Exception) {
        null
    } finally {
        try {
            snapshot.close()
        } catch (_: Exception) {
            // A failed close must not break the thumbnail path.
        }
    }
    if (bitmap == null) {
        try {
            diskCache?.remove(key)
        } catch (_: Exception) {
            // Ignore corrupt-entry cleanup failures; the next read will miss and refetch.
        }
    }
    return bitmap
}

private fun writeDiskThumbnail(diskCache: DiskCache?, key: String, bitmap: Bitmap) {
    val editor = try {
        diskCache?.openEditor(key)
    } catch (_: Exception) {
        null
    } ?: return
    try {
        val file = editor.data.toFile()
        file.parentFile?.mkdirs()
        val written = file.outputStream().buffered().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        if (!written) throw IOException("Unable to encode thumbnail")
        editor.commit()
    } catch (_: Exception) {
        try {
            editor.abort()
        } catch (_: Exception) {
            // Best-effort cleanup only.
        }
    }
}

/** Chooses a bounded square request size from Coil's resolved size. */
fun requestedThumbnailPx(size: Size): Int {
    val width = (size.width as? Dimension.Pixels)?.px
    val height = (size.height as? Dimension.Pixels)?.px
    val requested = maxOf(width ?: 0, height ?: 0)
    return if (requested > 0) requested.coerceIn(MIN_THUMBNAIL_PX, MAX_THUMBNAIL_PX) else DEFAULT_THUMBNAIL_PX
}

const val MIN_THUMBNAIL_PX: Int = 32
const val DEFAULT_THUMBNAIL_PX: Int = 512
const val MAX_THUMBNAIL_PX: Int = 1024
