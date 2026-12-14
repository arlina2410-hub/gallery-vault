package com.example.gallerypoc.core.backup.recovery

import androidx.room.Room
import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.PendingSend
import com.example.gallerypoc.core.backup.provider.ReconciliationSource
import com.example.gallerypoc.core.backup.provider.RemoteEntry
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.database.BackupTransactions
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.entity.BackupTargetEntity
import com.example.gallerypoc.core.database.entity.ContentBlobEntity
import com.example.gallerypoc.core.model.AttemptOutcome
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.EncryptionMode
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.TargetStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StartupRecoveryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var db: GalleryDatabase
    private lateinit var transactions: BackupTransactions
    private lateinit var stagingDir: File
    private val clock = FakeClock(1_000_000_000L)
    private val source = FakeSource()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            GalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        transactions = BackupTransactions(db, clock)
        stagingDir = temporaryFolder.newFolder("staging")
        runBlocking { db.backupTargetDao().insert(target()) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun foundPersistsCompleteRemoteRefAndReconcilesAttempt() = runBlocking {
        val seeded = seedUpload()
        File(stagingDir, "unrelated.part").writeText("orphan")
        source.lookup = found(seeded.txId)

        val report = recovery().run()

        val record = db.backupRecordDao().findById(seeded.recordId)!!
        assertEquals(1, report.inFlightAttempts)
        assertEquals(1, report.reconciledRemote)
        assertEquals(2, report.orphansDeleted)
        assertEquals(BackupState.BACKED_UP, record.state)
        assertEquals(77L, record.remoteMessageId)
        assertEquals("file-u", record.remoteFileUniqueId)
        assertEquals("thumb-u", record.remoteThumbUniqueId)
        assertEquals(1_000_000_000L, record.remoteAcknowledgedAtMs)
        val attempt = db.uploadAttemptDao().findByTx(seeded.txId)!!
        assertEquals(AttemptOutcome.RECONCILED_REMOTE, attempt.outcome)
        assertFalse(seeded.staged.exists())
    }

    @Test
    fun notFoundWithoutPendingRequeuesAndClosesAttemptAsOrphaned() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.NotFound

        val report = recovery().run()

        assertEquals(1, report.requeued)
        val record = db.backupRecordDao().findById(seeded.recordId)!!
        assertEquals(BackupState.QUEUED, record.state)
        assertNull(record.clientTxId)
        assertEquals(AttemptOutcome.ORPHANED, db.uploadAttemptDao().findByTx(seeded.txId)?.outcome)
        assertFalse(seeded.staged.exists())
    }

    @Test
    fun unknownRemoteFailsRetryableAndKeepsNoOrphan() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.Unknown(
            com.example.gallerypoc.core.model.ProviderError(
                null,
                "network",
                com.example.gallerypoc.core.model.ProviderErrorKind.NETWORK,
            ),
        )

        val report = recovery().run()

        assertEquals(1, report.failedUnknown)
        assertEquals(
            BackupState.FAILED_RETRYABLE,
            db.backupRecordDao().findById(seeded.recordId)?.state,
        )
        assertEquals(AttemptOutcome.FAILED, db.uploadAttemptDao().findByTx(seeded.txId)?.outcome)
        assertFalse(seeded.staged.exists())
    }

    @Test
    fun pendingSendIsAdoptedAndNeverRequeued() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.NotFound
        source.pending = listOf(PendingSend(seeded.txId, pendingId = 5, failed = false))

        val report = recovery().run()

        assertEquals(1, report.adoptedPending)
        assertEquals(0, report.requeued)
        assertEquals(
            BackupState.RECONCILIATION_REQUIRED,
            db.backupRecordDao().findById(seeded.recordId)?.state,
        )
        assertEquals(AttemptOutcome.IN_FLIGHT, db.uploadAttemptDao().findByTx(seeded.txId)?.outcome)
        assertTrue(seeded.staged.exists())
        assertTrue(source.deleted.isEmpty())
    }

    @Test
    fun tdlibDroppedTheSendOnRestartRequeues() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.NotFound
        source.pending = emptyList()

        val report = recovery().run()

        assertEquals(1, report.requeued)
        assertEquals(BackupState.QUEUED, db.backupRecordDao().findById(seeded.recordId)?.state)
        assertEquals(AttemptOutcome.ORPHANED, db.uploadAttemptDao().findByTx(seeded.txId)?.outcome)
    }

    @Test
    fun tdlibResumedTheSendIsFoundOnTheRemote() = runBlocking {
        val seeded = seedUpload()
        source.lookup = found(seeded.txId)
        source.pending = emptyList()

        val report = recovery().run()

        assertEquals(1, report.reconciledRemote)
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(seeded.recordId)?.state)
    }

    @Test
    fun failedPendingIsDeletedBeforeRequeueing() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.NotFound
        source.pending = listOf(PendingSend(seeded.txId, pendingId = 6, failed = true))

        val report = recovery().run()

        assertEquals(1, report.pendingDeleted)
        assertEquals(1, report.requeued)
        assertEquals(listOf(seeded.txId), source.deleted)
        assertEquals(BackupState.QUEUED, db.backupRecordDao().findById(seeded.recordId)?.state)
        assertEquals(AttemptOutcome.ORPHANED, db.uploadAttemptDao().findByTx(seeded.txId)?.outcome)
    }

    @Test
    fun failedPendingThatCannotBeDeletedIsNotRequeued() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.NotFound
        source.pending = listOf(PendingSend(seeded.txId, pendingId = 6, failed = true))
        source.deleteResult = false

        val report = recovery().run()

        assertEquals(0, report.requeued)
        assertEquals(1, report.failedUnknown)
        assertEquals(
            BackupState.FAILED_RETRYABLE,
            db.backupRecordDao().findById(seeded.recordId)?.state,
        )
    }

    @Test
    fun pendingCheckFailureNeverRequeues() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.NotFound
        source.pendingThrows = true

        val report = recovery().run()

        assertEquals(0, report.requeued)
        assertEquals(1, report.failedUnknown)
        assertEquals(
            BackupState.FAILED_RETRYABLE,
            db.backupRecordDao().findById(seeded.recordId)?.state,
        )
    }

    @Test
    fun foundWinsOverAStaleFailedPendingAndDeletesIt() = runBlocking {
        val seeded = seedUpload()
        source.lookup = found(seeded.txId)
        source.pending = listOf(PendingSend(seeded.txId, pendingId = 7, failed = true))

        val report = recovery().run()

        assertEquals(1, report.reconciledRemote)
        assertEquals(1, report.pendingDeleted)
        assertEquals(listOf(seeded.txId), source.deleted)
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(seeded.recordId)?.state)
    }

    @Test
    fun foundDeletesAStaleNonFailedPendingCopy() = runBlocking {
        val seeded = seedUpload()
        source.lookup = found(seeded.txId)
        source.pending = listOf(PendingSend(seeded.txId, pendingId = 8, failed = false))

        val report = recovery().run()

        assertEquals(1, report.reconciledRemote)
        assertEquals(1, report.pendingDeleted)
        assertEquals(listOf(seeded.txId), source.deleted)
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(seeded.recordId)?.state)
    }

    @Test
    fun lookupUsesFiveMinuteLookback() = runBlocking {
        val seeded = seedUpload()
        source.lookup = RemoteLookup.NotFound
        val startedAt = db.uploadAttemptDao().findByTx(seeded.txId)!!.startedAtMs

        recovery().run()

        assertEquals(startedAt - 5 * 60_000, source.lastSinceMs)
    }

    @Test
    fun killDuringStagingReturnsRecordToQueuedAndSweepsOrphanFile() = runBlocking {
        db.contentBlobDao().insertIgnore(
            ContentBlobEntity(
                sha256 = SHA,
                sizeBytes = 4,
                mimeType = "image/jpeg",
                firstSeenAtMs = 1,
            ),
        )
        val recordId = checkNotNull(transactions.enqueueBackup(SHA, TARGET_ID))
        assertTrue(transactions.beginStaging(recordId))
        val orphan = File(stagingDir, "stage-before-begin-upload.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val report = recovery().run()

        assertEquals(0, report.inFlightAttempts)
        assertEquals(1, report.orphansDeleted)
        assertFalse(orphan.exists())
        assertEquals(BackupState.QUEUED, db.backupRecordDao().findById(recordId)?.state)
    }

    private fun recovery() = StartupRecovery(transactions, source, stagingDir)

    private suspend fun seedUpload(txId: String = "tx-1"): Seeded {
        db.contentBlobDao().insertIgnore(
            ContentBlobEntity(
                sha256 = SHA,
                sizeBytes = 4,
                mimeType = "image/jpeg",
                firstSeenAtMs = 1,
            ),
        )
        val recordId = checkNotNull(transactions.enqueueBackup(SHA, TARGET_ID))
        assertTrue(transactions.beginStaging(recordId))
        val staged = File(stagingDir, "staged-$txId.bin").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        assertTrue(
            transactions.beginUpload(
                recordId = recordId,
                clientTxId = txId,
                stagedFilePath = staged.path,
                stagedSha256 = SHA,
                stagedBytes = 4,
            ) != null,
        )
        return Seeded(recordId, txId, staged)
    }

    private fun found(txId: String) = RemoteLookup.Found(
        RemoteEntry(
            remoteRef = RemoteRef(77, "file-u", "thumb-u"),
            caption = caption(txId),
        ),
    )

    private fun caption(txId: String) = CaptionV1Codec.decode(
        CaptionV1Codec.encode(
            CaptionV1(
                txId = txId,
                blobSha256 = SHA,
                sizeBytes = 4,
                timestampMs = 1,
                width = 2,
                height = 2,
                durationMs = null,
                mimeType = "image/jpeg",
                album = null,
                displayName = "a.jpg",
            ),
        ),
    )!!

    private fun target() = BackupTargetEntity(
        targetId = TARGET_ID,
        providerType = "fake",
        accountIdentifier = "user-1",
        destinationType = DestinationType.SAVED_MESSAGES,
        destinationChatId = null,
        isActive = true,
        status = TargetStatus.ACTIVE,
        encryptionMode = EncryptionMode.NONE_DISCLOSED,
    )

    private data class Seeded(val recordId: Long, val txId: String, val staged: File)

    private class FakeSource : ReconciliationSource {
        var lookup: RemoteLookup = RemoteLookup.NotFound
        var pending: List<PendingSend>? = emptyList()
        var pendingThrows = false
        var deleteResult = true
        val deleted = mutableListOf<String>()
        var lastSinceMs: Long = -1

        override suspend fun findByTx(txId: String, sinceMs: Long): RemoteLookup {
            lastSinceMs = sinceMs
            return lookup
        }

        override suspend fun pendingSends(): List<PendingSend> {
            if (pendingThrows) throw IllegalStateException("pending check failed")
            return pending.orEmpty()
        }

        override suspend fun deletePendingSend(txId: String): Boolean {
            if (deleteResult) {
                deleted += txId
                pending = pending?.filterNot { it.txId == txId }
            }
            return deleteResult
        }
    }

    private companion object {
        const val TARGET_ID = "target-1"
        val SHA = "a".repeat(64)
    }
}
