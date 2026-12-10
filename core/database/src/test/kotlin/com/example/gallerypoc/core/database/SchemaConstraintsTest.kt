package com.example.gallerypoc.core.database

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.SourceStatus
import com.example.gallerypoc.core.model.TargetStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SchemaConstraintsTest {
    private lateinit var db: GalleryDatabase

    @Before
    fun setUp() {
        db = openInMemoryDatabase()
        runBlocking {
            db.backupTargetDao().insert(testTarget())
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun backupRecordIsUniquePerTargetAndBlob() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        db.backupRecordDao().insert(testRecord())

        val failure = runCatching {
            db.backupRecordDao().insert(testRecord(updatedAtMs = 2))
        }
        assertTrue(failure.exceptionOrNull() is SQLiteConstraintException)
        assertEquals(1, db.backupRecordDao().listByTarget(TEST_TARGET_ID).size)
    }

    @Test
    fun remoteMessageIdIsUniquePerTargetButManyNullsAreAllowed() = runBlocking {
        listOf(TEST_SHA_A, TEST_SHA_B, "c".repeat(64), "d".repeat(64)).forEach {
            db.contentBlobDao().insertIgnore(testBlob(it))
        }
        db.backupRecordDao().insert(testRecord(blobSha256 = TEST_SHA_A))
        db.backupRecordDao().insert(testRecord(blobSha256 = TEST_SHA_B))
        db.backupRecordDao().insert(
            testRecord(blobSha256 = "c".repeat(64), remoteMessageId = 42),
        )

        val failure = runCatching {
            db.backupRecordDao().insert(
                testRecord(blobSha256 = "d".repeat(64), remoteMessageId = 42),
            )
        }
        assertTrue(failure.exceptionOrNull() is SQLiteConstraintException)
        assertEquals(3, db.backupRecordDao().listByTarget(TEST_TARGET_ID).size)
    }

    @Test
    fun deletingRecordCascadesToUploadAttempts() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        val recordId = db.backupRecordDao().insert(testRecord())
        db.uploadAttemptDao().insert(testAttempt(recordId))
        assertEquals(1, db.uploadAttemptDao().count())

        db.backupRecordDao().delete(recordId)
        assertEquals(0, db.uploadAttemptDao().count())
    }

    @Test
    fun duplicateClientTxIdIsRejected() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_B))
        val first = db.backupRecordDao().insert(testRecord(blobSha256 = TEST_SHA_A))
        val second = db.backupRecordDao().insert(testRecord(blobSha256 = TEST_SHA_B))
        db.uploadAttemptDao().insert(testAttempt(recordId = first, clientTxId = "tx-1"))

        val failure = runCatching {
            db.uploadAttemptDao().insert(testAttempt(recordId = second, clientTxId = "tx-1"))
        }
        assertTrue(failure.exceptionOrNull() is SQLiteConstraintException)
        assertEquals(1, db.uploadAttemptDao().count())
    }

    @Test
    fun failingSecondStatementRollsBackTheFirst() = runBlocking {
        val blob = testBlob(sha256 = "e".repeat(64))
        val target = testTarget(targetId = "target-2", destinationChatId = "chat-1")

        val result = runCatching {
            db.withTransaction {
                db.contentBlobDao().insertIgnore(blob)
                db.backupTargetDao().insert(target)
                db.backupTargetDao().insert(target)
            }
        }

        assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
        assertNull(db.contentBlobDao().find(blob.sha256))
        assertNull(db.backupTargetDao().find(target.targetId))
    }

    @Test
    fun targetDestinationIsUniqueWhenChatIdIsNotNull() = runBlocking {
        db.backupTargetDao().insert(
            testTarget(targetId = "target-2", destinationChatId = "chat-1"),
        )

        val failure = runCatching {
            db.backupTargetDao().insert(
                testTarget(targetId = "target-3", destinationChatId = "chat-1"),
            )
        }
        assertTrue(failure.exceptionOrNull() is SQLiteConstraintException)
    }

    @Test
    fun notVisibleSourceStatusNeverTouchesBackupRecords() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        db.localMediaDao().upsert(testMedia())
        val recordId = db.backupRecordDao().insert(
            testRecord(state = BackupState.QUEUED, updatedAtMs = 5),
        )

        val affected = db.localMediaDao().markNotVisible("external_primary", listOf(1))

        assertEquals(1, affected)
        assertEquals(
            SourceStatus.NOT_VISIBLE,
            db.localMediaDao().find("external_primary", 1)?.sourceStatus,
        )
        val record = db.backupRecordDao().findById(recordId)
        assertEquals(BackupState.QUEUED, record?.state)
        assertEquals(5L, record?.updatedAtMs)
        assertNull(record?.remoteAcknowledgedAtMs)

        // Nothing in the media update turns a record into REMOTE_MISSING or MISSING.
        assertEquals(
            0,
            db.backupRecordDao().listByTarget(TEST_TARGET_ID)
                .count { it.state == BackupState.REMOTE_MISSING },
        )
        assertEquals(TargetStatus.ACTIVE, db.backupTargetDao().find(TEST_TARGET_ID)?.status)
    }
}
