package com.example.gallerypoc.core.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gallerypoc.core.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class ThumbnailGeneratorInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun photoThumbnailIsJpegWithinDimensionAndByteLimits() = runBlocking {
        val source = writeJpeg("thumb-source.jpg", 1200, 800, noisy = false)
        val generator = ThumbnailGenerator(context, uniqueDir("thumb-out-1"))

        val result = generator.generate(Uri.fromFile(source), MediaType.PHOTO)

        assertTrue(result is ThumbnailResult.Success)
        val thumb = (result as ThumbnailResult.Success).thumbnail
        assertTrue(thumb.file.length() <= ThumbnailGenerator.MAX_BYTES)
        assertEquals(ThumbnailGenerator.MAX_SIDE_PX, thumb.width)
        assertTrue(thumb.height <= ThumbnailGenerator.MAX_SIDE_PX)
        assertTrue(abs(thumb.width.toFloat() / thumb.height - 1.5f) < 0.02f)
        val decoded = BitmapFactory.decodeFile(thumb.file.absolutePath)
        assertEquals(thumb.width, decoded.width)
        assertEquals(thumb.height, decoded.height)
        decoded.recycle()
    }

    @Test
    fun noisyPhotoStaysInsideTheByteBudget() = runBlocking {
        val source = writeJpeg("thumb-noise.jpg", 1000, 1000, noisy = true)
        val generator = ThumbnailGenerator(context, uniqueDir("thumb-out-2"))

        val result = generator.generate(Uri.fromFile(source), MediaType.PHOTO)

        assertTrue(result is ThumbnailResult.Success)
        val thumb = (result as ThumbnailResult.Success).thumbnail
        assertTrue(thumb.file.length() <= ThumbnailGenerator.MAX_BYTES)
        assertTrue(thumb.width <= ThumbnailGenerator.MAX_SIDE_PX)
        assertTrue(thumb.height <= ThumbnailGenerator.MAX_SIDE_PX)
    }

    @Test
    fun exifOrientationIsAppliedBeforeScaling() = runBlocking {
        val source = writeJpeg("thumb-rotated.jpg", 400, 200, noisy = false)
        ExifInterface(source.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val generator = ThumbnailGenerator(context, uniqueDir("thumb-out-3"))

        val result = generator.generate(Uri.fromFile(source), MediaType.PHOTO)

        assertTrue(result is ThumbnailResult.Success)
        val thumb = (result as ThumbnailResult.Success).thumbnail
        assertEquals(160, thumb.width)
        assertEquals(320, thumb.height)
    }

    private fun uniqueDir(name: String): File =
        File(context.cacheDir, name).apply { deleteRecursively() }

    private fun writeJpeg(name: String, width: Int, height: Int, noisy: Boolean): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val value = if (noisy) {
                    ((x * 31 + y * 17) * 2654435761L).toInt()
                } else {
                    Color.rgb(x * 255 / width, y * 255 / height, 128)
                }
                pixels[y * width + x] = value
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        val file = File(context.cacheDir, name)
        file.outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)
        }
        bitmap.recycle()
        return file
    }
}
