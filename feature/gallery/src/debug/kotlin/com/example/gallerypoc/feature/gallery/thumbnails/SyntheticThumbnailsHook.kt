package com.example.gallerypoc.feature.gallery.thumbnails

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Must match `SyntheticMediaFactory.VOLUME_NAME` in the debug app source set. */
internal const val SYNTHETIC_VOLUME_NAME: String = "debug_synthetic"
internal const val SYNTHETIC_URI_SCHEME: String = "synthetic"

/**
 * Debug-only hook called by [createGalleryImageLoader]. Registers the in-memory placeholder
 * fetcher before the default components; the release stub adds nothing.
 */
internal fun ComponentRegistry.Builder.addVariantImageComponents(@Suppress("UNUSED_PARAMETER") context: Context) {
    add(SyntheticMediaThumbnailFetcherFactory())
    add(SyntheticUriFetcherFactory())
}

/** Deterministic, memory-only placeholder for the P8 synthetic dataset. Never touches disk. */
internal class SyntheticPlaceholderFetcher(
    private val key: Long,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.Default) {
        val sizePx = requestedThumbnailPx(options.size)
        val bitmap = renderPlaceholder(key = key, sizePx = sizePx)
        ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = true,
            dataSource = DataSource.MEMORY,
        )
    }
}

private class SyntheticMediaThumbnailFetcherFactory : Fetcher.Factory<MediaThumbnailRequest> {
    override fun create(
        data: MediaThumbnailRequest,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher? = if (data.volumeName == SYNTHETIC_VOLUME_NAME) {
        SyntheticPlaceholderFetcher(key = data.mediaStoreId, options = options)
    } else {
        null
    }
}

private class SyntheticUriFetcherFactory : Fetcher.Factory<Uri> {
    override fun create(
        data: Uri,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher? {
        if (data.scheme != SYNTHETIC_URI_SCHEME) return null
        val key = data.lastPathSegment?.toLongOrNull()
            ?: data.toString().hashCode().toLong()
        return SyntheticPlaceholderFetcher(key = key, options = options)
    }
}

internal fun renderPlaceholder(key: Long, sizePx: Int): Bitmap {
    val size = sizePx.coerceIn(MIN_THUMBNAIL_PX, MAX_THUMBNAIL_PX)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val hue = ((key % 360L) + 360L) % 360L
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.drawColor(Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.42f, 0.72f)))
    paint.color = Color.HSVToColor(
        floatArrayOf(((hue + 47L) % 360L).toFloat(), 0.34f, 0.88f),
    )
    canvas.drawCircle(size * 0.68f, size * 0.32f, size * 0.34f, paint)
    paint.color = Color.HSVToColor(
        floatArrayOf(((hue + 310L) % 360L).toFloat(), 0.48f, 0.52f),
    )
    canvas.drawRect(0f, size * 0.72f, size.toFloat(), size.toFloat(), paint)
    paint.color = Color.HSVToColor(
        floatArrayOf(((hue + 120L) % 360L).toFloat(), 0.55f, 0.62f),
    )
    val stripeWidth = (size * 0.12f).coerceAtLeast(2f)
    val offset = ((key % 5L) + 5L) % 5L * stripeWidth
    canvas.drawRect(offset, size * 0.58f, stripeWidth * 3f + offset, size * 0.66f, paint)
    return bitmap
}
