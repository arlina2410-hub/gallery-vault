package com.example.gallerypoc.debug

import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntheticMediaFactoryTest {
    private val nowMs = 1_800_000_000_000L

    @Test
    fun factoryIsDeterministicAndScopedToSyntheticVolume() {
        val first = SyntheticMediaFactory.entity(index = 0, nowMs = nowMs, total = 50_000)
        val again = SyntheticMediaFactory.entity(index = 0, nowMs = nowMs, total = 50_000)
        val second = SyntheticMediaFactory.entity(index = 1, nowMs = nowMs, total = 50_000)

        assertEquals(first, again)
        assertNotEquals(first, second)
        assertEquals(SyntheticMediaFactory.VOLUME_NAME, first.volumeName)
        assertEquals(SyntheticMediaFactory.ID_BASE, first.mediaStoreId)
        assertEquals(SyntheticMediaFactory.ID_BASE + 1, second.mediaStoreId)
        assertTrue(first.contentUri.startsWith("synthetic://"))
        assertNull(first.blobSha256)
        assertEquals(HashStatus.NONE, first.hashStatus)
        assertEquals(BackupIntent.EXCLUDED, first.backupIntent)
        assertEquals(SourceStatus.PRESENT, first.sourceStatus)
        assertTrue(first.relativePath.startsWith("Synthetic/"))
    }

    @Test
    fun datasetSpansFourYearsWithVideosFavoritesAndBuckets() {
        var videos = 0
        var favorites = 0
        val buckets = mutableSetOf<String>()
        var newest = Long.MIN_VALUE
        var oldest = Long.MAX_VALUE
        for (index in 0 until 50_000) {
            val entity = SyntheticMediaFactory.entity(index = index, nowMs = nowMs, total = 50_000)
            assertEquals(SyntheticMediaFactory.VOLUME_NAME, entity.volumeName)
            newest = maxOf(newest, entity.sortTimeMs)
            oldest = minOf(oldest, entity.sortTimeMs)
            if (entity.mediaType == MediaType.VIDEO) {
                videos += 1
                assertTrue(entity.durationMs != null)
            } else {
                assertNull(entity.durationMs)
            }
            if (entity.isFavorite) favorites += 1
            buckets += entity.bucketId
        }
        assertEquals(nowMs, newest)
        assertTrue("span should cover roughly four years", newest - oldest >= SyntheticMediaFactory.SPAN_MS - 3_000_000L)
        assertTrue("videos should be every 7th row", videos in 7_140..7_146)
        assertTrue("favorites should be every 17th row", favorites in 2_940..2_944)
        assertEquals(SyntheticMediaFactory.BUCKET_COUNT, buckets.size)
    }
}
