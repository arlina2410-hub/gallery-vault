package com.example.gallerypoc.core.media

import androidx.room.Room
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.MediaIndexTransactions
import com.example.gallerypoc.core.database.SyncCheckpointKeys
import com.example.gallerypoc.core.database.entity.ContentBlobEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaIndexerTest {
    private lateinit var db: GalleryDatabase
    private lateinit var source: FakeMediaStoreSource
    private lateinit var access: FakeAccessProvider
    private lateinit var transactions: MediaIndexTransactions
    private lateinit var indexer: MediaIndexer
    private val clock = FakeClock(1_700_000_000_000L)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            GalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        source = FakeMediaStoreSource()
        access = FakeAccessProvider(MediaAccess.FULL)
        transactions = MediaIndexTransactions(db, clock)
        indexer = MediaIndexer(
            transactions = transactions,
            source = source,
            accessProvider = access,
            batchSize = 2,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun firstSyncIndexesImagesAndVideosNewestFirstInBatches() = runBlocking {
        val oldest = source.add(
            displayName = "oldest.jpg",
            sizeBytes = 100,
            dateTakenMs = 1_000,
            dateModifiedSec = 10,
            width = 10,
            height = 20,
        )
        val second = source.add(
            displayName = "clip.mp4",
            mediaType = MediaType.VIDEO,
            sizeBytes = 2_000,
            dateTakenMs = null,
            dateModifiedSec = 20,
            width = 1920,
            height = 1080,
            durationMs = 4_500,
            bucketId = "bucket-video",
            bucketName = "Movies",
        )
        val middle = source.add(
            displayName = "middle.jpg",
            sizeBytes = 300,
            dateTakenMs = 3_000,
            dateModifiedSec = 30,
        )
        val fourth = source.add(
            displayName = "fourth.jpg",
            sizeBytes = 400,
            dateTakenMs = 0,
            dateModifiedSec = 40,
        )
        val newest = source.add(
            displayName = "newest.jpg",
            sizeBytes = 500,
            dateTakenMs = 9_000,
            dateModifiedSec = 50,
        )

        val result = indexer.sync(SyncReason.START)

        assertTrue(result.fullRescan)
        assertFalse(result.noAccess)
        assertEquals(1, result.volumesProcessed)
        assertEquals(5, result.itemsUpserted)
        assertEquals(0, result.markedMissing)
        assertEquals(0, result.markedNotVisible)
        assertEquals(listOf(0 to 2, 2 to 2, 4 to 2), source.newestFirstCalls)
        assertEquals(5L, db.localMediaDao().count())

        val oldestRow = db.localMediaDao().find("external_primary", oldest.mediaStoreId)
        assertNotNull(oldestRow)
        assertEquals("oldest.jpg", oldestRow?.displayName)
        assertEquals(MediaType.PHOTO, oldestRow?.mediaType)
        assertEquals("image/jpeg", oldestRow?.mimeType)
        assertEquals("content://media/external_primary/file/${oldest.mediaStoreId}", oldestRow?.contentUri)
        assertEquals(1_000L, oldestRow?.sortTimeMs)
        assertEquals("100|10|${oldest.generationModified}", oldestRow?.fingerprint)
        assertEquals(10, oldestRow?.width)
        assertEquals(20, oldestRow?.height)
        assertEquals(SourceStatus.PRESENT, oldestRow?.sourceStatus)
        assertFalse(oldestRow?.isFavorite == true)
        assertNull(oldestRow?.blobSha256)
        assertEquals(HashStatus.NONE, oldestRow?.hashStatus)
        assertEquals(BackupIntent.DEFAULT, oldestRow?.backupIntent)

        val videoRow = db.localMediaDao().find("external_primary", second.mediaStoreId)
        assertEquals(MediaType.VIDEO, videoRow?.mediaType)
        assertEquals("video/mp4", videoRow?.mimeType)
        assertEquals(20_000L, videoRow?.sortTimeMs)
        assertEquals(1_920, videoRow?.width)
        assertEquals(1_080, videoRow?.height)
        assertEquals(4_500L, videoRow?.durationMs)
        assertEquals("bucket-video", videoRow?.bucketId)
        assertEquals("Movies", videoRow?.bucketName)

        // date_taken = 0 is treated as unavailable (G5), so sort_time falls back to date_modified.
        assertEquals(40_000L, db.localMediaDao().find("external_primary", fourth.mediaStoreId)?.sortTimeMs)
        assertEquals(9_000L, db.localMediaDao().find("external_primary", newest.mediaStoreId)?.sortTimeMs)
        assertNotNull(middle)

        assertEquals("v1", transactions.readCheckpoint(SyncCheckpointKeys.MEDIA_VERSION))
        assertEquals(
            newest.generationModified.toString(),
            transactions.readCheckpoint(SyncCheckpointKeys.mediaGeneration("external_primary")),
        )
    }

    @Test
    fun editUpdatesMediaStoreColumnsAndPreservesAppAndBackupData() = runBlocking {
        val item = source.add(
            displayName = "original.jpg",
            sizeBytes = 1_024,
            dateTakenMs = 5_000,
            dateModifiedSec = 100,
        )
        indexer.sync(SyncReason.START)

        val sha = "a".repeat(64)
        db.contentBlobDao().insertIgnore(
            ContentBlobEntity(sha256 = sha, sizeBytes = 1_024, mimeType = "image/jpeg", firstSeenAtMs = 1),
        )
        val original = db.localMediaDao().find("external_primary", item.mediaStoreId)
        assertNotNull(original)
        db.localMediaDao().upsert(
            original!!.copy(
                isFavorite = true,
                blobSha256 = sha,
                hashStatus = HashStatus.DONE,
                backupIntent = BackupIntent.WANT,
            ),
        )

        val edited = source.update(item.mediaStoreId) {
            it.copy(
                displayName = "edited.jpg",
                sizeBytes = 2_048,
                dateTakenMs = null,
                dateModifiedSec = 200,
            )
        }
        val result = indexer.sync(SyncReason.CONTENT_CHANGED)

        assertEquals(1, result.itemsUpserted)
        val row = db.localMediaDao().find("external_primary", item.mediaStoreId)
        assertNotNull(row)
        assertEquals("edited.jpg", row?.displayName)
        assertEquals(2_048L, row?.sizeBytes)
        assertEquals(200L, row?.dateModifiedSec)
        assertEquals(edited.generationModified, row?.generationModified)
        assertEquals("2048|200|${edited.generationModified}", row?.fingerprint)
        // DATE_ADDED stays at the original insertion time (100) while modification advances to 200,
        // so the §6.1 coalesce uses date added before date modified.
        assertEquals(100L, row?.dateAddedSec)
        assertEquals(100_000L, row?.sortTimeMs)
        assertEquals(SourceStatus.MODIFIED, row?.sourceStatus)
        // App- and backup-owned columns are untouched by the MediaStore upsert.
        assertEquals(true, row?.isFavorite)
        assertEquals(sha, row?.blobSha256)
        assertEquals(HashStatus.DONE, row?.hashStatus)
        assertEquals(BackupIntent.WANT, row?.backupIntent)
    }

    @Test
    fun deleteMarksRowsMissingWithoutDeletingThem() = runBlocking {
        val keep = source.add(displayName = "keep.jpg", dateModifiedSec = 100)
        val removed = source.add(displayName = "removed.jpg", dateModifiedSec = 200)
        indexer.sync(SyncReason.START)

        source.delete(removed.mediaStoreId)
        val result = indexer.sync(SyncReason.RESUME)

        assertEquals(1, result.markedMissing)
        assertEquals(2L, db.localMediaDao().count())
        val removedRow = db.localMediaDao().find("external_primary", removed.mediaStoreId)
        assertNotNull(removedRow)
        assertEquals(SourceStatus.MISSING, removedRow?.sourceStatus)
        assertEquals("removed.jpg", removedRow?.displayName)
        assertEquals(SourceStatus.PRESENT, db.localMediaDao().find("external_primary", keep.mediaStoreId)?.sourceStatus)
    }

    @Test
    fun partialAccessRevokeMarksNotVisibleAndRegrantRestoresOldGenerationItems() = runBlocking {
        val a = source.add(displayName = "a.jpg", dateModifiedSec = 100)
        val b = source.add(displayName = "b.jpg", dateModifiedSec = 200)
        indexer.sync(SyncReason.START)
        val rowA = db.localMediaDao().find("external_primary", a.mediaStoreId)
        assertNotNull(rowA)
        db.localMediaDao().upsert(rowA!!.copy(isFavorite = true))

        // Partial access: the user narrows the selection; A is no longer visible.
        access.access = MediaAccess.PARTIAL
        source.setVisible(a.mediaStoreId, false)
        val revoke = indexer.sync(SyncReason.PERMISSION_CHANGED)

        assertEquals(1, revoke.markedNotVisible)
        assertEquals(0, revoke.markedMissing)
        assertEquals(2L, db.localMediaDao().count())
        assertEquals(
            SourceStatus.NOT_VISIBLE,
            db.localMediaDao().find("external_primary", a.mediaStoreId)?.sourceStatus,
        )
        assertEquals(
            SourceStatus.PRESENT,
            db.localMediaDao().find("external_primary", b.mediaStoreId)?.sourceStatus,
        )

        // Regrant A without changing its generation, and grant a never-indexed file that also
        // carries an old generation (below the delta checkpoint).
        source.setVisible(a.mediaStoreId, true)
        val oldGenerationNew = source.add(
            displayName = "c.jpg",
            dateModifiedSec = 150,
            generationModified = 1L,
        )
        val regrant = indexer.sync(SyncReason.PERMISSION_CHANGED)

        assertEquals(2, regrant.itemsUpserted)
        assertEquals(3L, db.localMediaDao().count())
        val restoredA = db.localMediaDao().find("external_primary", a.mediaStoreId)
        assertEquals(SourceStatus.PRESENT, restoredA?.sourceStatus)
        assertEquals(true, restoredA?.isFavorite)
        val newRow = db.localMediaDao().find("external_primary", oldGenerationNew.mediaStoreId)
        assertNotNull(newRow)
        assertEquals(SourceStatus.PRESENT, newRow?.sourceStatus)
        assertEquals(1L, newRow?.generationModified)
    }

    @Test
    fun revokingAllAccessMarksRowsNotVisibleAndRegrantRestoresThem() = runBlocking {
        val a = source.add(displayName = "a.jpg", dateModifiedSec = 100)
        indexer.sync(SyncReason.START)

        access.access = MediaAccess.NONE
        val revoked = indexer.sync(SyncReason.PERMISSION_CHANGED)
        assertTrue(revoked.noAccess)
        assertEquals(1, revoked.markedNotVisible)
        assertEquals(1L, db.localMediaDao().count())
        assertEquals(
            SourceStatus.NOT_VISIBLE,
            db.localMediaDao().find("external_primary", a.mediaStoreId)?.sourceStatus,
        )

        access.access = MediaAccess.FULL
        val restored = indexer.sync(SyncReason.PERMISSION_CHANGED)
        assertFalse(restored.noAccess)
        assertEquals(1, restored.itemsUpserted)
        assertEquals(
            SourceStatus.PRESENT,
            db.localMediaDao().find("external_primary", a.mediaStoreId)?.sourceStatus,
        )
    }

    @Test
    fun favoriteAndBackupDataSurviveFullRescanOnVersionChange() = runBlocking {
        val a = source.add(displayName = "a.jpg", sizeBytes = 1_000, dateModifiedSec = 100)
        indexer.sync(SyncReason.START)

        val sha = "b".repeat(64)
        db.contentBlobDao().insertIgnore(
            ContentBlobEntity(sha256 = sha, sizeBytes = 1_000, mimeType = "image/jpeg", firstSeenAtMs = 1),
        )
        val rowA = db.localMediaDao().find("external_primary", a.mediaStoreId)
        assertNotNull(rowA)
        db.localMediaDao().upsert(
            rowA!!.copy(
                isFavorite = true,
                blobSha256 = sha,
                hashStatus = HashStatus.DONE,
                backupIntent = BackupIntent.WANT,
            ),
        )
        // Change without bumping generation; only a full rescan sees the new display name.
        source.update(a.mediaStoreId, bumpGeneration = false) {
            it.copy(displayName = "renamed.jpg")
        }
        // Add an item with an old generation: a delta scan would miss it, a full rescan finds it.
        val oldGeneration = source.add(
            displayName = "old-generation.jpg",
            dateModifiedSec = 50,
            generationModified = 1L,
        )
        source.storeVersion = "v2"

        val result = indexer.sync(SyncReason.START)

        assertTrue(result.fullRescan)
        assertTrue(source.newestFirstCalls.isNotEmpty())
        assertEquals("v2", transactions.readCheckpoint(SyncCheckpointKeys.MEDIA_VERSION))
        assertEquals(2L, db.localMediaDao().count())

        val rescanA = db.localMediaDao().find("external_primary", a.mediaStoreId)
        assertEquals("renamed.jpg", rescanA?.displayName)
        assertEquals(SourceStatus.PRESENT, rescanA?.sourceStatus)
        assertEquals(true, rescanA?.isFavorite)
        assertEquals(sha, rescanA?.blobSha256)
        assertEquals(HashStatus.DONE, rescanA?.hashStatus)
        assertEquals(BackupIntent.WANT, rescanA?.backupIntent)

        val oldRow = db.localMediaDao().find("external_primary", oldGeneration.mediaStoreId)
        assertNotNull(oldRow)
        assertEquals("old-generation.jpg", oldRow?.displayName)
        assertEquals(SourceStatus.PRESENT, oldRow?.sourceStatus)
    }

    @Test
    fun multiVolumeSyncReconcilesVolumesIndependentlyAndStoresPerVolumeCheckpoints() = runBlocking {
        val multiSource = FakeMediaStoreSource(
            volumes = listOf("external_primary", "external_sd"),
        )
        val multiIndexer = MediaIndexer(
            transactions = transactions,
            source = multiSource,
            accessProvider = access,
            batchSize = 2,
        )
        val primary = multiSource.add(
            volumeName = "external_primary",
            displayName = "phone.jpg",
            dateModifiedSec = 100,
        )
        val sd = multiSource.add(
            volumeName = "external_sd",
            displayName = "sd.jpg",
            dateModifiedSec = 200,
        )

        val first = multiIndexer.sync(SyncReason.START)

        assertEquals(2, first.volumesProcessed)
        assertEquals(2, first.itemsUpserted)
        assertNotNull(db.localMediaDao().find("external_primary", primary.mediaStoreId))
        assertNotNull(db.localMediaDao().find("external_sd", sd.mediaStoreId))
        assertEquals(
            primary.generationModified.toString(),
            transactions.readCheckpoint(SyncCheckpointKeys.mediaGeneration("external_primary")),
        )
        assertEquals(
            sd.generationModified.toString(),
            transactions.readCheckpoint(SyncCheckpointKeys.mediaGeneration("external_sd")),
        )

        multiSource.delete(sd.mediaStoreId, volumeName = "external_sd")
        val second = multiIndexer.sync(SyncReason.RESUME)

        assertEquals(1, second.markedMissing)
        assertEquals(
            SourceStatus.PRESENT,
            db.localMediaDao().find("external_primary", primary.mediaStoreId)?.sourceStatus,
        )
        assertEquals(
            SourceStatus.MISSING,
            db.localMediaDao().find("external_sd", sd.mediaStoreId)?.sourceStatus,
        )
    }

    @Test
    fun mediaStoreSyncNeverTouchesPickerRows() = runBlocking {
        val pickerRow = MediaStoreItem(
            volumeName = "picker",
            mediaStoreId = 42L,
            contentUri = "content://picker/picked",
            relativePath = "Picker/",
            displayName = "picked.jpg",
            mimeType = "image/jpeg",
            mediaType = MediaType.PHOTO,
            sizeBytes = 123,
            dateTakenMs = null,
            dateModifiedSec = 10,
            generationModified = 0,
            width = 1,
            height = 1,
            durationMs = null,
            bucketId = "picker",
            bucketName = "picker",
        ).toEntity().copy(
            isFavorite = true,
            backupIntent = BackupIntent.WANT,
        )
        db.localMediaDao().upsert(pickerRow)

        access.access = MediaAccess.NONE
        val noAccess = indexer.sync(SyncReason.PERMISSION_CHANGED)
        assertTrue(noAccess.noAccess)
        assertEquals(
            SourceStatus.PRESENT,
            db.localMediaDao().find("picker", 42L)?.sourceStatus,
        )

        access.access = MediaAccess.FULL
        source.add(displayName = "camera.jpg", dateModifiedSec = 100)
        indexer.sync(SyncReason.RESUME)

        val pickerAfter = db.localMediaDao().find("picker", 42L)
        assertNotNull(pickerAfter)
        assertEquals(SourceStatus.PRESENT, pickerAfter?.sourceStatus)
        assertEquals(true, pickerAfter?.isFavorite)
        assertEquals(BackupIntent.WANT, pickerAfter?.backupIntent)
        assertEquals(2L, db.localMediaDao().count())
    }

    @Test
    fun mediaStoreSyncNeverTouchesDebugSyntheticRows() = runBlocking {
        val synthetic = MediaStoreItem(
            volumeName = "debug_synthetic",
            mediaStoreId = 9_000_000_000_000L,
            contentUri = "synthetic://media/debug_synthetic/9000000000000",
            relativePath = "Synthetic/Album-01/",
            displayName = "synthetic_00000.jpg",
            mimeType = "image/jpeg",
            mediaType = MediaType.PHOTO,
            sizeBytes = 123,
            dateTakenMs = 500,
            dateModifiedSec = 1,
            generationModified = 1,
            width = 1,
            height = 1,
            durationMs = null,
            bucketId = "synthetic-bucket-01",
            bucketName = "Synthetic 01",
        ).toEntity().copy(
            backupIntent = BackupIntent.EXCLUDED,
            hashStatus = HashStatus.NONE,
            sourceStatus = SourceStatus.PRESENT,
        )
        db.localMediaDao().insert(synthetic)

        val result = indexer.sync(SyncReason.PERMISSION_CHANGED)
        assertEquals(0, result.markedMissing)
        assertEquals(0, result.markedNotVisible)
        assertEquals(
            SourceStatus.PRESENT,
            db.localMediaDao().find("debug_synthetic", 9_000_000_000_000L)?.sourceStatus,
        )

        access.access = MediaAccess.NONE
        val noAccess = indexer.sync(SyncReason.PERMISSION_CHANGED)
        assertTrue(noAccess.noAccess)
        assertEquals(
            SourceStatus.PRESENT,
            db.localMediaDao().find("debug_synthetic", 9_000_000_000_000L)?.sourceStatus,
        )
    }

    @Test
    fun olderApiDeltaUsesDateModifiedWithOverlapAndStillReconcilesDeletes() = runBlocking {
        val oldSource = FakeMediaStoreSource(supportsGeneration = false)
        val oldIndexer = MediaIndexer(
            transactions = transactions,
            source = oldSource,
            accessProvider = access,
            batchSize = 2,
        )
        val first = oldSource.add(displayName = "first.jpg", dateModifiedSec = 1_000)
        val second = oldSource.add(displayName = "second.jpg", dateModifiedSec = 900)
        oldIndexer.sync(SyncReason.START)
        assertEquals(
            "1000",
            transactions.readCheckpoint(SyncCheckpointKeys.mediaGeneration("external_primary")),
        )

        // New file whose DATE_MODIFIED is inside the 5-second overlap window (998 >= 1000 - 5).
        val overlapItem = oldSource.add(displayName = "overlap.jpg", dateModifiedSec = 998)
        oldIndexer.sync(SyncReason.CONTENT_CHANGED)
        assertEquals(995L, oldSource.lastDateThreshold)
        assertNotNull(
            db.localMediaDao().find("external_primary", overlapItem.mediaStoreId),
        )

        // Edit with a newer DATE_MODIFIED updates the row and marks it MODIFIED.
        oldSource.update(first.mediaStoreId) {
            it.copy(displayName = "first-edited.jpg", dateModifiedSec = 1_010)
        }
        oldIndexer.sync(SyncReason.CONTENT_CHANGED)
        val edited = db.localMediaDao().find("external_primary", first.mediaStoreId)
        assertEquals("first-edited.jpg", edited?.displayName)
        assertEquals(SourceStatus.MODIFIED, edited?.sourceStatus)
        assertEquals(
            "1010",
            transactions.readCheckpoint(SyncCheckpointKeys.mediaGeneration("external_primary")),
        )

        // Delete is not reported by the delta query; ID reconciliation marks MISSING.
        oldSource.delete(second.mediaStoreId)
        val result = oldIndexer.sync(SyncReason.RESUME)
        assertEquals(1, result.markedMissing)
        assertEquals(
            SourceStatus.MISSING,
            db.localMediaDao().find("external_primary", second.mediaStoreId)?.sourceStatus,
        )
    }
}
