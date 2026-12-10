package com.example.gallerypoc.core.database

import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.RemoteIndexEntry
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteIndexAndObserversTest {
    private lateinit var db: GalleryDatabase
    private lateinit var transactions: BackupTransactions
    private val clock = FakeClock(1_000)

    @Before
    fun setUp() {
        db = openInMemoryDatabase()
        transactions = BackupTransactions(db, clock)
        runBlocking {
            db.backupTargetDao().insert(testTarget())
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(
        sha256: String,
        messageId: Long,
        thumbUniqueId: String? = null,
    ): RemoteIndexEntry = RemoteIndexEntry(
        blobSha256 = sha256,
        sizeBytes = 1_024,
        mimeType = "image/jpeg",
        remoteRef = RemoteRef(messageId, "file-$messageId", thumbUniqueId),
    )

    @Test
    fun applyRemoteIndexPageCreatesBlobsRecordsAndCheckpoint() = runBlocking {
        val entries = listOf(
            entry(TEST_SHA_A, messageId = 10, thumbUniqueId = "thumb-a"),
            entry(TEST_SHA_B, messageId = 11),
        )

        assertEquals(2, transactions.applyRemoteIndexPage(TEST_TARGET_ID, entries, "cursor-1"))

        assertEquals(2, db.contentBlobDao().count())
        val first = db.backupRecordDao().findByTargetAndBlob(TEST_TARGET_ID, TEST_SHA_A)
        assertEquals(BackupState.BACKED_UP, first?.state)
        assertEquals(10L, first?.remoteMessageId)
        assertEquals("file-10", first?.remoteFileUniqueId)
        assertEquals("thumb-a", first?.remoteThumbUniqueId)
        assertEquals(1_000L, first?.remoteAcknowledgedAtMs)

        val cursorKey = SyncCheckpointKeys.remoteIndexCursor(TEST_TARGET_ID)
        assertEquals("cursor-1", db.syncCheckpointDao().value(cursorKey))

        // Re-applying the same page is idempotent and advances the checkpoint.
        assertEquals(2, transactions.applyRemoteIndexPage(TEST_TARGET_ID, entries, "cursor-2"))
        assertEquals(2, db.backupRecordDao().listByTarget(TEST_TARGET_ID).size)
        assertEquals(2, db.contentBlobDao().count())
        assertEquals("cursor-2", db.syncCheckpointDao().value(cursorKey))
    }

    @Test
    fun applyRemoteIndexPageUpdatesAnExistingBackedUpRecord() = runBlocking {
        transactions.applyRemoteIndexPage(
            TEST_TARGET_ID,
            listOf(entry(TEST_SHA_A, messageId = 10)),
            cursor = "cursor-1",
        )

        transactions.applyRemoteIndexPage(
            TEST_TARGET_ID,
            listOf(entry(TEST_SHA_A, messageId = 12, thumbUniqueId = "thumb-new")),
            cursor = "cursor-2",
        )

        val record = db.backupRecordDao().findByTargetAndBlob(TEST_TARGET_ID, TEST_SHA_A)
        assertEquals(1, db.backupRecordDao().listByTarget(TEST_TARGET_ID).size)
        assertEquals(12L, record?.remoteMessageId)
        assertEquals("thumb-new", record?.remoteThumbUniqueId)
        assertEquals(BackupState.BACKED_UP, record?.state)
    }

    @Test
    fun applyRemoteIndexPageLeavesUnrelatedRecordsAlone() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_B))
        val queuedId = transactions.enqueueBackup(TEST_SHA_B, TEST_TARGET_ID)
        checkNotNull(queuedId)

        transactions.applyRemoteIndexPage(
            TEST_TARGET_ID,
            listOf(entry(TEST_SHA_A, messageId = 10)),
            cursor = "cursor-1",
        )

        val queued = db.backupRecordDao().findById(queuedId)
        assertEquals(BackupState.QUEUED, queued?.state)
        assertNull(queued?.remoteMessageId)
        assertEquals("cursor-1", db.syncCheckpointDao().value(SyncCheckpointKeys.remoteIndexCursor(TEST_TARGET_ID)))
    }

    @Test
    fun queueAndCountsAreObservable() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_B))
        db.backupRecordDao().insert(
            testRecord(blobSha256 = TEST_SHA_A, state = BackupState.QUEUED, updatedAtMs = 100),
        )
        db.backupRecordDao().insert(
            testRecord(blobSha256 = TEST_SHA_B, state = BackupState.BACKED_UP, updatedAtMs = 200),
        )

        val queue = db.backupRecordDao().observeQueue().first()
        assertEquals(2, queue.size)
        assertEquals(listOf(BackupState.BACKED_UP, BackupState.QUEUED), queue.map { it.state })

        val counts = db.backupRecordDao().observeCountsByState().first()
            .associate { it.state to it.count }
        assertEquals(1L, counts[BackupState.QUEUED])
        assertEquals(1L, counts[BackupState.BACKED_UP])
    }

    @Test
    fun localMediaIsObservable() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        db.localMediaDao().upsert(testMedia(mediaStoreId = 2))
        db.localMediaDao().upsert(testMedia(mediaStoreId = 1))

        assertEquals(
            listOf(1L, 2L),
            db.localMediaDao().observeAll().first().map { it.mediaStoreId }.sorted(),
        )
    }
}
