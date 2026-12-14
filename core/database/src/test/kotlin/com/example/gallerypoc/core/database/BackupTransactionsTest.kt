package com.example.gallerypoc.core.database

import com.example.gallerypoc.core.model.AttemptOutcome
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.ClassifiedError
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.PauseReason
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.SourceStatus
import com.example.gallerypoc.core.model.TargetStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupTransactionsTest {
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

    private suspend fun queuedRecord(blobSha256: String = TEST_SHA_A): Long {
        db.contentBlobDao().insertIgnore(testBlob(blobSha256))
        return checkNotNull(transactions.enqueueBackup(blobSha256, TEST_TARGET_ID))
    }

    private suspend fun uploadingRecord(
        blobSha256: String = TEST_SHA_A,
        clientTxId: String = "tx-1",
    ): Long {
        val recordId = queuedRecord(blobSha256)
        assertTrue(transactions.beginStaging(recordId))
        checkNotNull(
            transactions.beginUpload(
                recordId = recordId,
                clientTxId = clientTxId,
                stagedFilePath = "/staging/a",
                stagedSha256 = blobSha256,
                stagedBytes = 1_024,
            ),
        )
        return recordId
    }

    @Test
    fun enqueueBackupCreatesOneQueuedRecord() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))

        val recordId = transactions.enqueueBackup(TEST_SHA_A, TEST_TARGET_ID)
        checkNotNull(recordId)
        assertNull(transactions.enqueueBackup(TEST_SHA_A, TEST_TARGET_ID))

        val record = db.backupRecordDao().findById(recordId)
        assertEquals(BackupState.QUEUED, record?.state)
        assertEquals(clock.nowMs(), record?.updatedAtMs)
        assertEquals(1, db.backupRecordDao().listByTarget(TEST_TARGET_ID).size)
    }

    @Test
    fun enqueueBackupCreatesBlobAndQueuedRecordAtomically() = runBlocking {
        val blob = testBlob(TEST_SHA_B)

        val recordId = transactions.enqueueBackup(blob, TEST_TARGET_ID)

        checkNotNull(recordId)
        assertEquals(blob, db.contentBlobDao().find(TEST_SHA_B))
        assertEquals(
            BackupState.QUEUED,
            db.backupRecordDao().findById(recordId)?.state,
        )
        assertNull(transactions.enqueueBackup(blob, TEST_TARGET_ID))
        assertEquals(1, db.backupRecordDao().listByTarget(TEST_TARGET_ID).size)
    }

    @Test
    fun beginUploadCommitsAttemptAndStateBeforeReturning() = runBlocking {
        val recordId = queuedRecord()
        assertTrue(transactions.beginStaging(recordId))
        clock.setTo(2_000)

        val attemptId = transactions.beginUpload(
            recordId = recordId,
            clientTxId = "tx-1",
            stagedFilePath = "/staging/a",
            stagedSha256 = TEST_SHA_A,
            stagedBytes = 1_024,
        )
        checkNotNull(attemptId)

        val record = db.backupRecordDao().findById(recordId)
        assertEquals(BackupState.UPLOADING, record?.state)
        assertEquals("tx-1", record?.clientTxId)

        val attempt = db.uploadAttemptDao().findByTx("tx-1")
        assertEquals(attemptId, attempt?.attemptId)
        assertEquals(AttemptOutcome.IN_FLIGHT, attempt?.outcome)
        assertEquals(1, attempt?.attemptNo)
        assertEquals(2_000L, attempt?.startedAtMs)
        assertEquals(TEST_SHA_A, attempt?.stagedSha256)

        // Re-entering with the same tx is a no-op, not a second attempt.
        assertEquals(
            attemptId,
            transactions.beginUpload(recordId, "tx-1", "/staging/other", TEST_SHA_A, 1),
        )
        assertEquals(1, db.uploadAttemptDao().count())
    }

    @Test
    fun beginUploadWithoutStagingIsIllegalAndWritesNothing() = runBlocking {
        val recordId = queuedRecord()

        assertNull(
            transactions.beginUpload(recordId, "tx-1", "/staging/a", TEST_SHA_A, 1_024),
        )

        assertEquals(BackupState.QUEUED, db.backupRecordDao().findById(recordId)?.state)
        assertEquals(0, db.uploadAttemptDao().count())
    }

    @Test
    fun commitAckIsIdempotentAndPersistsRemoteRef() = runBlocking {
        val recordId = uploadingRecord()
        clock.setTo(3_000)
        val ref = RemoteRef(messageId = 555, fileUniqueId = "file-u", thumbUniqueId = "thumb-u")

        assertTrue(transactions.commitAck("tx-1", ref))

        val record = db.backupRecordDao().findById(recordId)
        assertEquals(BackupState.BACKED_UP, record?.state)
        assertEquals(555L, record?.remoteMessageId)
        assertEquals("file-u", record?.remoteFileUniqueId)
        assertEquals("thumb-u", record?.remoteThumbUniqueId)
        assertEquals(3_000L, record?.remoteAcknowledgedAtMs)
        assertEquals(3_000L, record?.updatedAtMs)

        val attempt = db.uploadAttemptDao().findByTx("tx-1")
        assertEquals(AttemptOutcome.SUCCEEDED, attempt?.outcome)
        assertEquals(3_000L, attempt?.completedAtMs)

        clock.setTo(4_000)
        assertTrue(transactions.commitAck("tx-1", ref))
        assertEquals(3_000L, db.backupRecordDao().findById(recordId)?.updatedAtMs)
        assertEquals(3_000L, db.uploadAttemptDao().findByTx("tx-1")?.completedAtMs)
    }

    @Test
    fun commitAckForUnknownTxIsSafe() = runBlocking {
        assertFalse(transactions.commitAck("no-such-tx", RemoteRef(1, null, null)))
        assertEquals(0, db.uploadAttemptDao().count())
        assertEquals(0, db.backupRecordDao().listByTarget(TEST_TARGET_ID).size)
    }

    @Test
    fun markFailureAppliesClassification() = runBlocking {
        val recordId = uploadingRecord()
        val classified = ClassifiedError(
            state = BackupState.FAILED_RETRYABLE,
            retryCount = 1,
            backoffMs = 30_000,
            nextRetryAtMs = clock.nowMs() + 30_000,
        )

        assertTrue(transactions.markFailure("tx-1", classified))

        val record = db.backupRecordDao().findById(recordId)
        assertEquals(BackupState.FAILED_RETRYABLE, record?.state)
        assertEquals(1, record?.retryCount)
        assertEquals(31_000L, record?.nextRetryAtMs)
        assertEquals(AttemptOutcome.FAILED, db.uploadAttemptDao().findByTx("tx-1")?.outcome)

        assertFalse(transactions.markFailure("tx-1", classified))
        assertEquals(BackupState.FAILED_RETRYABLE, db.backupRecordDao().findById(recordId)?.state)
    }

    @Test
    fun markFailureWithIllegalTargetWritesNothing() = runBlocking {
        val recordId = uploadingRecord()
        val classified = ClassifiedError(
            state = BackupState.PAUSED_CONSTRAINTS,
            retryCount = 0,
            pauseReason = PauseReason.LOW_STORAGE,
        )

        // UPLOADING has no legal edge to PAUSED_CONSTRAINTS in PRD §7.1: no write, not even a
        // partial attempt update.
        assertFalse(transactions.markFailure("tx-1", classified))

        val record = db.backupRecordDao().findById(recordId)
        assertEquals(BackupState.UPLOADING, record?.state)
        assertNull(record?.pauseReason)
        assertEquals(AttemptOutcome.IN_FLIGHT, db.uploadAttemptDao().findByTx("tx-1")?.outcome)
    }

    @Test
    fun startupRecoveryMovesInFlightParentsToReconciliation() = runBlocking {
        val recordId = uploadingRecord()

        val recovered = transactions.startupRecovery()

        assertEquals(1, recovered.size)
        assertEquals("tx-1", recovered.single().clientTxId)
        assertEquals("/staging/a", recovered.single().stagedFilePath)
        assertEquals(
            BackupState.RECONCILIATION_REQUIRED,
            db.backupRecordDao().findById(recordId)?.state,
        )
        assertEquals(AttemptOutcome.IN_FLIGHT, db.uploadAttemptDao().findByTx("tx-1")?.outcome)

        // A late ack after recovery is still legal and resolves the record.
        assertTrue(transactions.commitAck("tx-1", RemoteRef(9, "file-u", null)))
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(recordId)?.state)
        assertEquals(AttemptOutcome.SUCCEEDED, db.uploadAttemptDao().findByTx("tx-1")?.outcome)
    }

    @Test
    fun startupRecoveryIgnoresCompletedAttempts() = runBlocking {
        val recordId = uploadingRecord()
        assertTrue(transactions.commitAck("tx-1", RemoteRef(9, null, null)))

        assertTrue(transactions.startupRecovery().isEmpty())
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(recordId)?.state)
    }

    @Test
    fun illegalStagingTransitionNeverWrites() = runBlocking {
        val recordId = uploadingRecord()
        assertTrue(transactions.commitAck("tx-1", RemoteRef(9, null, null)))

        assertFalse(transactions.beginStaging(recordId))
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(recordId)?.state)
    }

    @Test
    fun accessLostBulkMovesOnlyLegalRecords() = runBlocking {
        val backedUpId = uploadingRecord(clientTxId = "tx-ok")
        assertTrue(transactions.commitAck("tx-ok", RemoteRef(9, null, null)))
        val failedId = uploadingRecord(TEST_SHA_B, clientTxId = "tx-failed")
        assertTrue(
            transactions.markFailure(
                "tx-failed",
                ClassifiedError(BackupState.FAILED_RETRYABLE, retryCount = 1),
            ),
        )
        val queuedId = queuedRecord("c".repeat(64))

        assertTrue(transactions.deactivateTarget(TEST_TARGET_ID, TargetStatus.ACCESS_LOST))

        val target = db.backupTargetDao().find(TEST_TARGET_ID)
        assertEquals(TargetStatus.ACCESS_LOST, target?.status)
        assertEquals(false, target?.isActive)
        assertEquals(BackupState.REMOTE_ACCESS_LOST, db.backupRecordDao().findById(backedUpId)?.state)
        assertEquals(BackupState.REMOTE_ACCESS_LOST, db.backupRecordDao().findById(queuedId)?.state)
        assertEquals(BackupState.FAILED_RETRYABLE, db.backupRecordDao().findById(failedId)?.state)
    }

    @Test
    fun accountChangedKeepsOldRecordStates() = runBlocking {
        val recordId = uploadingRecord()
        assertTrue(transactions.commitAck("tx-1", RemoteRef(9, null, null)))

        assertTrue(
            transactions.deactivateTarget(TEST_TARGET_ID, TargetStatus.INACTIVE_ACCOUNT_CHANGED),
        )

        assertEquals(
            TargetStatus.INACTIVE_ACCOUNT_CHANGED,
            db.backupTargetDao().find(TEST_TARGET_ID)?.status,
        )
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(recordId)?.state)
    }

    @Test
    fun deactivatingUnknownTargetDoesNothing() = runBlocking {
        assertFalse(transactions.deactivateTarget("missing", TargetStatus.ACCESS_LOST))
    }

    @Test
    fun startupRecoveryReturnsStrandedStagingRecordToQueued() = runBlocking {
        val recordId = queuedRecord()
        assertTrue(transactions.beginStaging(recordId))

        assertTrue(transactions.startupRecovery().isEmpty())
        assertEquals(BackupState.QUEUED, db.backupRecordDao().findById(recordId)?.state)
    }

    @Test
    fun markLocalSourceModifiedUpdatesMediaForRehashWithoutTouchingRecord() = runBlocking {
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        db.localMediaDao().upsert(testMedia())
        val recordId = checkNotNull(transactions.enqueueBackup(TEST_SHA_A, TEST_TARGET_ID))

        assertTrue(transactions.markLocalSourceModified("external_primary", 1))

        val media = db.localMediaDao().find("external_primary", 1)
        assertEquals(SourceStatus.MODIFIED, media?.sourceStatus)
        assertEquals(HashStatus.PENDING, media?.hashStatus)
        assertEquals(BackupState.QUEUED, db.backupRecordDao().findById(recordId)?.state)
    }
}
