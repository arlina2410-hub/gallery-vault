package com.example.gallerypoc.debug

import androidx.room.Room
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class DebugSyntheticSeederTest {
    private lateinit var db: GalleryDatabase
    private lateinit var seeder: DebugSyntheticSeeder
    private val clock = FakeClock(1_800_000_000_000L)
    private val realRow = LocalMediaEntity(
        volumeName = "external_primary",
        mediaStoreId = 77L,
        contentUri = "content://media/external_primary/images/media/77",
        relativePath = "DCIM/Camera/",
        displayName = "IMG_77.jpg",
        mimeType = "image/jpeg",
        mediaType = MediaType.PHOTO,
        sizeBytes = 1_024L,
        dateTakenMs = 1_700_000_000_000L,
        dateModifiedSec = 1_700_000_000L,
        dateAddedSec = 1_700_000_000L,
        generationModified = 1L,
        sortTimeMs = 1_700_000_000_000L,
        width = 100,
        height = 100,
        bucketId = "camera-bucket",
        bucketName = "Camera",
        blobSha256 = null,
        hashStatus = HashStatus.NONE,
        fingerprint = "77|1700000000|1",
        backupIntent = BackupIntent.DEFAULT,
        sourceStatus = SourceStatus.PRESENT,
    )

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            GalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        seeder = DebugSyntheticSeeder(db, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun seedAndClearOnlyTouchSyntheticVolume() = runBlocking {
        db.localMediaDao().insert(realRow)

        val seeded = seeder.seed(count = 250)
        assertEquals(250, seeded.inserted)
        assertEquals(250L, seeded.syntheticRows)
        assertEquals(251L, seeded.totalRows)
        assertEquals(250L, db.localMediaDao().countByVolume(SyntheticMediaFactory.VOLUME_NAME))
        assertEquals(realRow, db.localMediaDao().find("external_primary", 77L))
        val synthetic = db.localMediaDao().find(SyntheticMediaFactory.VOLUME_NAME, SyntheticMediaFactory.ID_BASE)
        assertNotNull(synthetic)
        assertEquals(BackupIntent.EXCLUDED, synthetic?.backupIntent)

        val cleared = seeder.clear()
        assertEquals(250, cleared.removed)
        assertEquals(0L, cleared.syntheticRows)
        assertEquals(1L, cleared.totalRows)
        assertEquals(realRow, db.localMediaDao().find("external_primary", 77L))
    }

    @Test
    fun reseedReplacesPreviousSyntheticRows() = runBlocking {
        db.localMediaDao().insert(realRow)
        seeder.seed(count = 40)
        val reseeded = seeder.seed(count = 10)
        assertEquals(40, reseeded.removed)
        assertEquals(10L, reseeded.syntheticRows)
        assertEquals(11L, reseeded.totalRows)
        assertNotNull(db.localMediaDao().find("external_primary", 77L))
    }
}
