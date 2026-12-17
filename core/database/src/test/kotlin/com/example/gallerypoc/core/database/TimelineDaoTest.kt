package com.example.gallerypoc.core.database

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimelineDaoTest {
    private lateinit var db: GalleryDatabase

    @Before
    fun setUp() {
        db = openInMemoryDatabase()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun timelineRowsFollowSortTimeThenIdDescendingAndSkipInvisibleStatuses() = runBlocking {
        val dao = db.timelineDao()
        listOf(
            media(1, sortTimeMs = 300, status = SourceStatus.PRESENT),
            media(4, sortTimeMs = 300, status = SourceStatus.MODIFIED),
            media(2, sortTimeMs = 500, status = SourceStatus.PRESENT),
            media(3, sortTimeMs = 100, status = SourceStatus.MISSING),
            media(5, sortTimeMs = 900, status = SourceStatus.NOT_VISIBLE),
        ).forEach { db.localMediaDao().insert(it) }

        val rows = dao.timelineRows("ALL", listOf(NO_HIDDEN_BUCKET))
        assertEquals(listOf(2L, 4L, 1L), rows.map { it.mediaStoreId })
        assertEquals(listOf(500L, 300L, 300L), rows.map { it.sortTimeMs })
        assertEquals(rows.map { it.mediaStoreId }, dao.page("ALL", listOf(NO_HIDDEN_BUCKET), 10, 0).map { it.mediaStoreId })
        assertEquals(listOf(4L, 1L), dao.page("ALL", listOf(NO_HIDDEN_BUCKET), 10, 1).map { it.mediaStoreId })
        assertEquals(listOf(1L), dao.page("ALL", listOf(NO_HIDDEN_BUCKET), 1, 2).map { it.mediaStoreId })
    }

    @Test
    fun hiddenBucketIdsAreExcludedFromBothRowsAndPages() = runBlocking {
        val dao = db.timelineDao()
        listOf(
            media(1, sortTimeMs = 400, bucketId = "keep", bucketName = "Camera"),
            media(2, sortTimeMs = 300, bucketId = "private", bucketName = "Camera"),
            media(3, sortTimeMs = 200, bucketId = "private2", bucketName = "Downloads"),
        ).forEach { db.localMediaDao().insert(it) }

        val hidden = listOf("private", "private2")
        assertEquals(listOf(1L), dao.timelineRows("ALL", hidden).map { it.mediaStoreId })
        assertEquals(listOf(1L), dao.page("ALL", hidden, 10, 0).map { it.mediaStoreId })
    }

    @Test
    fun chipsFilterCameraVideosFavoritesScreenshotsAndDownloads() = runBlocking {
        val dao = db.timelineDao()
        listOf(
            media(1, sortTimeMs = 700, bucketName = "Camera", isFavorite = true),
            media(2, sortTimeMs = 600, bucketName = "Camera", mediaType = MediaType.VIDEO),
            media(3, sortTimeMs = 500, bucketName = "Screenshots"),
            media(4, sortTimeMs = 400, bucketName = "Download"),
            media(5, sortTimeMs = 300, bucketName = "Downloads"),
            media(6, sortTimeMs = 200, bucketName = "Pictures"),
            media(7, sortTimeMs = 100, bucketName = "Other", isFavorite = true),
        ).forEach { db.localMediaDao().insert(it) }

        suspend fun ids(filter: String) = dao.timelineRows(filter, listOf(NO_HIDDEN_BUCKET)).map { it.mediaStoreId }

        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L), ids("ALL"))
        assertEquals(listOf(1L, 2L), ids("CAMERA"))
        assertEquals(listOf(2L), ids("VIDEOS"))
        assertEquals(listOf(1L, 7L), ids("FAVORITES"))
        assertEquals(listOf(3L), ids("SCREENSHOTS"))
        assertEquals(listOf(4L, 5L), ids("DOWNLOADS"))
        assertEquals(ids("CAMERA"), dao.page("CAMERA", listOf(NO_HIDDEN_BUCKET), 10, 0).map { it.mediaStoreId })
    }

    @Test
    fun allStatusesOutsidePresentAndModifiedStayHidden() = runBlocking {
        val dao = db.timelineDao()
        SourceStatus.entries.forEachIndexed { index, status ->
            db.localMediaDao().insert(media(index + 1L, sortTimeMs = index * 100L + 1L, status = status))
        }

        val returned = dao.timelineRows("ALL", listOf(NO_HIDDEN_BUCKET))
        val expected = SourceStatus.entries
            .filter { it == SourceStatus.PRESENT || it == SourceStatus.MODIFIED }
            .map { it }
        assertTrue(expected.isNotEmpty())
        assertEquals(expected.size, returned.size)
        val statuses = SourceStatus.entries.filter { it == SourceStatus.PRESENT || it == SourceStatus.MODIFIED }
        assertEquals(statuses.size, dao.page("ALL", listOf(NO_HIDDEN_BUCKET), 50, 0).size)
        assertFalse(returned.any { it.mediaStoreId == 0L })
    }

    companion object {
        const val NO_HIDDEN_BUCKET = "\u0000__none__"

        fun media(
            id: Long,
            sortTimeMs: Long = id,
            status: SourceStatus = SourceStatus.PRESENT,
            bucketId: String = "bucket-$id",
            bucketName: String = "Camera",
            mediaType: MediaType = MediaType.PHOTO,
            isFavorite: Boolean = false,
        ): LocalMediaEntity = LocalMediaEntity(
            volumeName = "external_primary",
            mediaStoreId = id,
            contentUri = "content://media/external_primary/file/$id",
            relativePath = "DCIM/Camera/",
            displayName = "IMG_$id.jpg",
            mimeType = if (mediaType == MediaType.VIDEO) "video/mp4" else "image/jpeg",
            mediaType = mediaType,
            sizeBytes = 1_024,
            dateTakenMs = sortTimeMs,
            dateModifiedSec = sortTimeMs / 1_000,
            generationModified = 1,
            sortTimeMs = sortTimeMs,
            bucketId = bucketId,
            bucketName = bucketName,
            isFavorite = isFavorite,
            hashStatus = HashStatus.NONE,
            fingerprint = "1024|1|1",
            backupIntent = BackupIntent.DEFAULT,
            sourceStatus = status,
        )
    }
}
