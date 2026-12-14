package com.example.gallerypoc.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.gallerypoc.core.model.MediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Produces the `InputThumbnail` JPEG (PRD §8.2 step 2): at most [MAX_SIDE_PX] on each side,
 * at most [MAX_BYTES], EXIF/video rotation applied, width and height returned for TDLib.
 */
class ThumbnailGenerator(
    private val context: Context,
    private val outputDir: File,
) {
    suspend fun generate(source: Uri, mediaType: MediaType): ThumbnailResult =
        withContext(Dispatchers.IO) {
            var decoded: Bitmap? = null
            var prepared: Bitmap? = null
            try {
                decoded = when (mediaType) {
                    MediaType.PHOTO -> decodePhoto(source)
                    MediaType.VIDEO -> decodeVideo(source)
                } ?: return@withContext ThumbnailResult.Failed("media could not be decoded")

                val scaled = scaleToFit(decoded, MAX_SIDE_PX)
                if (scaled !== decoded) {
                    decoded.recycle()
                    decoded = null
                }
                prepared = scaled
                val encoded = encodeWithinLimits(scaled)
                    ?: return@withContext ThumbnailResult.Failed("thumbnail could not be compressed")
                if (!outputDir.isDirectory && !outputDir.mkdirs()) {
                    return@withContext ThumbnailResult.Failed("thumbnail directory unavailable")
                }
                val file = File(outputDir, "thumb-${UUID.randomUUID()}.jpg")
                try {
                    file.writeBytes(encoded.bytes)
                } catch (cancelled: CancellationException) {
                    file.delete()
                    throw cancelled
                } catch (_: Exception) {
                    file.delete()
                    return@withContext ThumbnailResult.Failed("thumbnail could not be written")
                }
                ThumbnailResult.Success(
                    Thumbnail(file = file, width = encoded.width, height = encoded.height),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ThumbnailResult.Failed("thumbnail generation failed")
            } finally {
                decoded?.takeIf { !it.isRecycled }?.recycle()
                prepared?.takeIf { !it.isRecycled }?.recycle()
            }
        }

    private fun decodePhoto(source: Uri): Bitmap? {
        val imageSource = ImageDecoder.createSource(context.contentResolver, source)
        return ImageDecoder.decodeBitmap(imageSource) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val longestSide = max(info.size.width, info.size.height)
            decoder.setTargetSampleSize(max(1, longestSide / (MAX_SIDE_PX * 2)))
        }
    }

    private fun decodeVideo(source: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, source)
            val videoWidth = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val videoHeight = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val frame = retriever.getScaledFrameAtTime(
                0L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                MAX_SIDE_PX * 2,
                MAX_SIDE_PX * 2,
            ) ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            return applyRotationIfNeeded(frame, videoWidth, videoHeight, rotation)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // The frame already copied; release failure is not actionable.
            }
        }
    }

    /**
     * Some platform versions return video frames already rotated; compare the frame aspect with
     * the metadata's display aspect before rotating again.
     */
    private fun applyRotationIfNeeded(
        frame: Bitmap,
        videoWidth: Int,
        videoHeight: Int,
        rotation: Int,
    ): Bitmap {
        if (rotation != 90 && rotation != 180 && rotation != 270) return frame
        val displayedAspect = if (videoWidth > 0 && videoHeight > 0) {
            if (rotation == 90 || rotation == 270) {
                videoHeight.toFloat() / videoWidth
            } else {
                videoWidth.toFloat() / videoHeight
            }
        } else {
            null
        }
        val frameAspect = frame.width.toFloat() / frame.height
        if (displayedAspect != null && abs(frameAspect - displayedAspect) <= displayedAspect * 0.05f) {
            return frame
        }
        val rotated = Bitmap.createBitmap(
            frame,
            0,
            0,
            frame.width,
            frame.height,
            Matrix().apply { postRotate(rotation.toFloat()) },
            true,
        )
        if (rotated !== frame) frame.recycle()
        return rotated
    }

    private fun encodeWithinLimits(bitmap: Bitmap): EncodedJpeg? {
        var current = bitmap
        var ownsCurrent = false
        try {
            repeat(MAX_SHRINK_STEPS) {
                val bytes = JpegSizeFitter(MAX_BYTES).firstWithinBudget { quality ->
                    compressJpeg(current, quality)
                }
                if (bytes != null) {
                    return EncodedJpeg(bytes, current.width, current.height)
                }
                val smaller = scaleBy(current, SHRINK_FACTOR) ?: return null
                if (ownsCurrent) current.recycle()
                current = smaller
                ownsCurrent = true
            }
            return null
        } finally {
            if (ownsCurrent) current.recycle()
        }
    }

    private fun scaleToFit(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longestSide = max(bitmap.width, bitmap.height)
        if (longestSide <= maxSide) return bitmap
        return scaleBy(bitmap, maxSide.toFloat() / longestSide)
            ?: bitmap
    }

    private fun scaleBy(bitmap: Bitmap, factor: Float): Bitmap? {
        val width = max(1, (bitmap.width * factor).roundToInt())
        val height = max(1, (bitmap.height * factor).roundToInt())
        if (width >= bitmap.width && height >= bitmap.height) return null
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun compressJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
        check(compressed) { "JPEG compression failed" }
        return output.toByteArray()
    }

    private data class EncodedJpeg(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
    )

    companion object {
        const val MAX_SIDE_PX: Int = 320
        const val MAX_BYTES: Int = 200_000
        private const val SHRINK_FACTOR = 0.75f
        private const val MAX_SHRINK_STEPS = 6
    }
}

/** Tries descending JPEG qualities and returns the first byte array within the budget. */
internal class JpegSizeFitter(private val maxBytes: Int) {
    fun firstWithinBudget(encodeAtQuality: (Int) -> ByteArray): ByteArray? {
        for (quality in QUALITIES) {
            val bytes = encodeAtQuality(quality)
            if (bytes.size <= maxBytes) return bytes
        }
        return null
    }

    private companion object {
        val QUALITIES = intArrayOf(90, 80, 70, 60, 50, 40, 30, 20, 10)
    }
}

data class Thumbnail(
    val file: File,
    val width: Int,
    val height: Int,
)

sealed interface ThumbnailResult {
    data class Success(val thumbnail: Thumbnail) : ThumbnailResult

    /** Sanitized reason; never contains a path, file name or other PII. */
    data class Failed(val reason: String) : ThumbnailResult
}
