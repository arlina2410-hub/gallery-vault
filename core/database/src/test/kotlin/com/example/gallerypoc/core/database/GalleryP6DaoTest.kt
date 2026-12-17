package com.example.gallerypoc.core.database

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GalleryP6DaoTest {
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
    fun albumsGroupByBucketIdEvenWhenDisplayNamesMatch() = runBlocking {
        val dao = db.galleryDao()
        listOf(
            media(1, name = "a.jpg", bucketId = "bucket-a", bucketName = "Camera", sortTime = 100),
            media(2, name = "b.jpg", bucketId = "bucket-a", bucketName = "Camera", sortTime = 400),
            media(3, name = "c.jpg", bucketId = "bucket-b", bucketName = "Camera", sortTime = 300),
            media(4, name = "gone.jpg", bucketId = "bucket-missing", status = SourceStatus.MISSING),
            media(5, name = "hidden.jpg", bucketId = "bucket-invisible", status = SourceStatus.NOT_VISIBLE),
        ).forEach { db.localMediaDao().insert(it) }

        val albums = dao.observeAlbums().first()
        assertEquals(listOf("bucket-a", "bucket-b"), albums.map { it.bucketId })
        val first = albums.first()
        assertEquals("Camera", first.bucketName)
        assertEquals(2, first.itemCount)
        assertEquals(400L, first.latestSortTimeMs)
        assertEquals("external_primary", first.coverVolumeName)
        assertEquals(2L, first.coverMediaStoreId)
        assertEquals("content://media/external_primary/file/2", first.coverContentUri)
        assertEquals("external_primary", albums[1].coverVolumeName)
        assertEquals(3L, albums[1].coverMediaStoreId)

        assertEquals(listOf(2L, 1L), dao.observeAlbumMedia("bucket-a").first().map { it.mediaStoreId })
    }

    @Test
    fun searchEscapesLikeWildcardsAndMatchesFilenameOrAlbum() = runBlocking {
        val dao = db.galleryDao()
        listOf(
            media(1, name = "IMG_100%.jpg", bucketName = "Camera", sortTime = 100),
            media(2, name = "IMG_1000.jpg", bucketName = "Camera", sortTime = 200),
            media(3, name = "IMG_1_0.jpg", bucketName = "Camera", sortTime = 300),
            media(4, name = "beach.jpg", bucketName = "Holiday", sortTime = 400),
            media(5, name = "gone.jpg", bucketName = "Holiday", status = SourceStatus.MISSING),
        ).forEach { db.localMediaDao().insert(it) }

        val percent = dao.observeSearchResults("%100\\%%", null, null, "DATE_TAKEN").first()
        assertEquals(listOf(1L), percent.map { it.mediaStoreId })

        val underscore = dao.observeSearchResults("%1\\_0%", null, null, "DATE_TAKEN").first()
        assertEquals(listOf(3L), underscore.map { it.mediaStoreId })

        val album = dao.observeSearchResults("%holiday%", null, null, "DATE_TAKEN").first()
        assertEquals(listOf(4L), album.map { it.mediaStoreId })

        val filename = dao.observeSearchResults("%img%", null, null, "DATE_TAKEN").first()
        assertEquals(listOf(3L, 2L, 1L), filename.map { it.mediaStoreId })
    }

    @Test
    fun searchFiltersNaturalDateWindowAndSupportsAllSorts() = runBlocking {
        val dao = db.galleryDao()
        listOf(
            media(1, name = "b.jpg", sortTime = 1_000, dateAdded = 500, size = 30),
            media(2, name = "a.jpg", sortTime = 2_000, dateAdded = 900, size = 10),
            media(3, name = "c.jpg", sortTime = 3_000, dateAdded = 100, size = 20),
        ).forEach { db.localMediaDao().insert(it) }

        val window = dao.observeSearchResults("%", 1_000, 3_000, "DATE_TAKEN").first()
        assertEquals(listOf(2L, 1L), window.map { it.mediaStoreId })

        suspend fun ids(sort: String) = dao.observeSearchResults("%", null, null, sort).first()
            .map { it.mediaStoreId }

        assertEquals(listOf(3L, 2L, 1L), ids("DATE_TAKEN"))
        assertEquals(listOf(2L, 1L, 3L), ids("DATE_ADDED"))
        assertEquals(listOf(2L, 1L, 3L), ids("NAME"))
        assertEquals(listOf(1L, 3L, 2L), ids("SIZE"))
    }

    @Test
    fun orderedMediaKeysRespectFilterHiddenBucketsAndVisibility() = runBlocking {
        val dao = db.galleryDao()
        listOf(
            media(1, bucketName = "Camera", sortTime = 300),
            media(2, bucketName = "Downloads", sortTime = 200),
            media(3, bucketId = "hidden", bucketName = "Camera", sortTime = 400),
            media(4, bucketName = "Camera", sortTime = 100, status = SourceStatus.NOT_VISIBLE),
        ).forEach { db.localMediaDao().insert(it) }

        val keys = dao.orderedMediaKeys("CAMERA", listOf("hidden"))
        assertEquals(listOf(1L), keys.map { it.mediaStoreId })
        val all = dao.orderedMediaKeys("ALL", listOf("hidden"))
        assertEquals(listOf(1L, 2L), all.map { it.mediaStoreId })

        val found = dao.mediaByVolumeAndIds("external_primary", listOf(1L, 2L))
        assertEquals(setOf(1L, 2L), found.map { it.mediaStoreId }.toSet())
        assertNotNull(dao.findMedia("external_primary", 1L))
    }

    private fun media(
        id: Long,
        name: String = "IMG_$id.jpg",
        bucketId: String = "bucket-$id",
        bucketName: String = "Camera",
        sortTime: Long = id,
        dateAdded: Long = id,
        size: Long = 1_000,
        status: SourceStatus = SourceStatus.PRESENT,
    ): LocalMediaEntity = LocalMediaEntity(
        volumeName = "external_primary",
        mediaStoreId = id,
        contentUri = "content://media/external_primary/file/$id",
        relativePath = "DCIM/$bucketName/",
        displayName = name,
        mimeType = "image/jpeg",
        mediaType = MediaType.PHOTO,
        sizeBytes = size,
        dateTakenMs = sortTime,
        dateModifiedSec = sortTime / 1_000,
        dateAddedSec = dateAdded,
        generationModified = 1,
        sortTimeMs = sortTime,
        bucketId = bucketId,
        bucketName = bucketName,
        hashStatus = HashStatus.NONE,
        fingerprint = "$size|$sortTime|1",
        backupIntent = BackupIntent.DEFAULT,
        sourceStatus = status,
    )
}
