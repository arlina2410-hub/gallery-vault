package com.example.gallerypoc.feature.gallery.thumbnails

import coil3.size.Dimension
import coil3.size.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailsTest {
    private val baseRequest = MediaThumbnailRequest(
        volumeName = "external_primary",
        mediaStoreId = 42,
        contentUri = "content://media/external_primary/file/42",
        generationModified = 7,
        dateModifiedSec = 1_700_000_000,
    )

    @Test
    fun thumbnailCacheKeyIncludesMediaIdentityAndModificationGeneration() {
        val key = thumbnailCacheKey(baseRequest)
        assertTrue(key.contains("external_primary"))
        assertTrue(key.contains("42"))
        assertTrue(key.contains("7"))
        assertTrue(key.contains("1700000000"))

        assertNotEquals(key, thumbnailCacheKey(baseRequest.copy(mediaStoreId = 43)))
        assertNotEquals(key, thumbnailCacheKey(baseRequest.copy(volumeName = "sd_card")))
        assertNotEquals(key, thumbnailCacheKey(baseRequest.copy(generationModified = 8)))
        assertNotEquals(key, thumbnailCacheKey(baseRequest.copy(dateModifiedSec = 1_700_000_001)))
        assertEquals(key, thumbnailCacheKey(baseRequest.copy(contentUri = "content://other")))
    }

    @Test
    fun diskCacheKeyIsLegalAndChangesWithIdentityGenerationAndSize() {
        val key = thumbnailDiskCacheKey(baseRequest, 512)
        assertTrue(Regex("[a-z0-9_-]{1,120}").matches(key))
        assertEquals(key, thumbnailDiskCacheKey(baseRequest, 512))
        assertNotEquals(key, thumbnailDiskCacheKey(baseRequest.copy(mediaStoreId = 43), 512))
        assertNotEquals(key, thumbnailDiskCacheKey(baseRequest.copy(generationModified = 8), 512))
        assertNotEquals(key, thumbnailDiskCacheKey(baseRequest.copy(dateModifiedSec = 1_700_000_001), 512))
        assertNotEquals(key, thumbnailDiskCacheKey(baseRequest, 256))
    }

    @Test
    fun requestedThumbnailPxClampsAndFallsBackToDefault() {
        assertEquals(512, requestedThumbnailPx(Size(Dimension.Undefined, Dimension.Undefined)))
        assertEquals(32, requestedThumbnailPx(Size(Dimension.Pixels(8), Dimension.Pixels(8))))
        assertEquals(128, requestedThumbnailPx(Size(Dimension.Pixels(128), Dimension.Undefined)))
        assertEquals(256, requestedThumbnailPx(Size(Dimension.Pixels(64), Dimension.Pixels(256))))
        assertEquals(1024, requestedThumbnailPx(Size(Dimension.Pixels(4096), Dimension.Pixels(4096))))
    }

    @Test
    fun normalDeviceCacheSizesScaleWithMemoryAndRam() {
        val sizes = ThumbnailCacheSizing.forDevice(
            isLowRam = false,
            memoryClassMb = 256,
            totalRamBytes = 8L * 1024L * 1024L * 1024L,
        )
        assertEquals(64L * 1024L * 1024L, sizes.memoryBytes)
        assertEquals((8L * 1024L * 1024L * 1024L) / 48L, sizes.diskBytes)
        assertTrue(sizes.memoryBytes <= 128L * 1024L * 1024L)
        assertTrue(sizes.diskBytes <= 384L * 1024L * 1024L)
    }

    @Test
    fun lowRamDeviceGetsSmallerClampedBudgets() {
        val low = ThumbnailCacheSizing.forDevice(
            isLowRam = true,
            memoryClassMb = 128,
            totalRamBytes = 2L * 1024L * 1024L * 1024L,
        )
        assertEquals(16L * 1024L * 1024L, low.memoryBytes)
        assertEquals((2L * 1024L * 1024L * 1024L) / 96L, low.diskBytes)
        assertTrue(low.memoryBytes <= 24L * 1024L * 1024L)
        assertTrue(low.diskBytes <= 64L * 1024L * 1024L)
    }

    @Test
    fun cacheBudgetsClampAtMinimumsAndMaximums() {
        val tinyNormal = ThumbnailCacheSizing.forDevice(
            isLowRam = false,
            memoryClassMb = 16,
            totalRamBytes = 0L,
        )
        assertEquals(24L * 1024L * 1024L, tinyNormal.memoryBytes)
        assertEquals(48L * 1024L * 1024L, tinyNormal.diskBytes)

        val tinyLow = ThumbnailCacheSizing.forDevice(
            isLowRam = true,
            memoryClassMb = 16,
            totalRamBytes = -1L,
        )
        assertEquals(8L * 1024L * 1024L, tinyLow.memoryBytes)
        assertEquals(16L * 1024L * 1024L, tinyLow.diskBytes)

        val huge = ThumbnailCacheSizing.forDevice(
            isLowRam = false,
            memoryClassMb = 2048,
            totalRamBytes = 128L * 1024L * 1024L * 1024L,
        )
        assertEquals(128L * 1024L * 1024L, huge.memoryBytes)
        assertEquals(384L * 1024L * 1024L, huge.diskBytes)

        val hugeLow = ThumbnailCacheSizing.forDevice(
            isLowRam = true,
            memoryClassMb = 2048,
            totalRamBytes = 128L * 1024L * 1024L * 1024L,
        )
        assertEquals(24L * 1024L * 1024L, hugeLow.memoryBytes)
        assertEquals(64L * 1024L * 1024L, hugeLow.diskBytes)
    }
}
