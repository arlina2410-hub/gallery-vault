package com.example.gallerypoc.core.backup.upload

import androidx.room.Room
import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderEvent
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
import com.example.gallerypoc.core.model.StageOutcome
import com.example.gallerypoc.core.model.UploadStager
import com.example.gallerypoc.core.model.TargetStatus
import com.example.gallerypoc.provider.fake.FakeBackupProvider
import com.example.gallerypoc.provider.fake.FakeFailure
import com.example.gallerypoc.provider.fake.FakeProviderBehavior
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UploadEngineTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var database: GalleryDatabase
    private lateinit var transactions: BackupTransactions
    private lateinit var stager: RecordingStager
    private lateinit var scope: CoroutineScope
    private lateinit var clock: FakeClock
    private var engine: UploadEngine? = null
    private var provider: FakeBackupProvider? = null

    @Before
    fun setUp() = runBlocking<Unit> {
        clock = FakeClock(1_000)
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            GalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        transactions = BackupTransactions(database, clock)
        stager = RecordingStager(temporaryFolder.newFolder("staging"))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        database.backupTargetDao().insert(
            BackupTargetEntity(
                targetId = TARGET_ID,
                providerType = "fake",
                accountIdentifier = "user-1",
                destinationType = DestinationType.SAVED_MESSAGES,
                isActive = true,
                status = TargetStatus.ACTIVE,
                encryptionMode = EncryptionMode.NONE_DISCLOSED,
            ),
        )
    }

    @After
    fun tearDown() {
        engine?.stop()
        scope.cancel()
        database.close()
    }

    @Test
    fun `happy path commits the ack and deletes staged bytes`() = runBlocking {
        val id = newRecord()
        startEngine()

        awaitState(id, BackupState.BACKED_UP)

        val record = checkNotNull(records().findById(id))
        assertNotNull(record.remoteMessageId)
        assertEquals(1, provider().uploadCount)
        assertEquals(AttemptOutcome.SUCCEEDED, attempts().findByTx(checkNotNull(record.clientTxId))?.outcome)
        assertTrue(stager.cleaned.isNotEmpty())
        assertTrue(stager.cleaned.none { it.exists() })
    }

    @Test
    fun `FLOOD_WAIT persists next_retry_at_ms and resumes after the window`() = runBlocking {
        val behavior = FakeProviderBehavior().apply {
            failuresBeforeSuccess = 1
            failure = FakeFailure.FloodWait(60)
        }
        val id = newRecord()
        startEngine(behavior)

        awaitState(id, BackupState.RATE_LIMITED)
        val nextRetryAt = checkNotNull(records().findById(id)?.nextRetryAtMs)
        assertTrue("wait must include the server's 60 s", nextRetryAt >= 61_000)
        assertTrue("wait must stay within the 10 % + 30 s jitter window", nextRetryAt <= 97_000)

        clock.setTo(nextRetryAt)
        awaitState(id, BackupState.BACKED_UP)
        assertEquals(2, provider().uploadCount)
    }

    @Test
    fun `retryable network failure backs off before the next attempt`() = runBlocking {
        val behavior = FakeProviderBehavior().apply {
            failuresBeforeSuccess = 1
            failure = FakeFailure.NetworkDrop
        }
        val id = newRecord()
        startEngine(behavior)

        awaitState(id, BackupState.FAILED_RETRYABLE)
        val nextRetryAt = checkNotNull(records().findById(id)?.nextRetryAtMs)
        assertEquals(31_000L, nextRetryAt)

        clock.setTo(nextRetryAt)
        awaitState(id, BackupState.BACKED_UP)
        assertEquals(2, provider().uploadCount)
    }

    @Test
    fun `pause stops new starts while pause-now cancels the in-flight send`() = runBlocking {
        // A slow send keeps the only permit busy so the second item cannot start before pause.
        val behavior = FakeProviderBehavior().apply { uploadDelayMs = 10_000 }
        val first = newRecord(SHA_A)
        startEngine(behavior, maxConcurrency = 1)

        awaitState(first, BackupState.UPLOADING)
        val second = newRecord(SHA_B)
        engine().pause()
        delay(100)
        assertEquals(BackupState.QUEUED, records().findById(second)?.state)

        engine().pauseNow()
        awaitState(first, BackupState.PAUSED_USER)
        assertTrue(stager.cleaned.isNotEmpty())
    }

    @Test
    fun `pause-now with an ambiguous answer keeps staging for reconciliation`() = runBlocking {
        val behavior = FakeProviderBehavior().apply {
            holdSends = true
            cancelAmbiguous = true
        }
        val id = newRecord()
        startEngine(behavior)

        awaitState(id, BackupState.UPLOADING)
        engine().pauseNow()
        awaitState(id, BackupState.RECONCILIATION_REQUIRED)
        assertTrue("ambiguous cancel must retain the staged bytes", stager.cleaned.isEmpty())
    }

    @Test
    fun `duplicate ack is idempotent and does not upload twice`() = runBlocking {
        val id = newRecord()
        startEngine()
        awaitState(id, BackupState.BACKED_UP)
        val record = checkNotNull(records().findById(id))
        val txId = checkNotNull(record.clientTxId)

        provider().emitEvent(
            ProviderEvent.Acked(
                txId,
                RemoteRef(
                    checkNotNull(record.remoteMessageId),
                    record.remoteFileUniqueId,
                    record.remoteThumbUniqueId,
                ),
            ),
        )
        delay(100)

        assertEquals(BackupState.BACKED_UP, records().findById(id)?.state)
        assertEquals(1, provider().uploadCount)
        assertEquals(1, attempts().listForRecord(id).size)
    }

    @Test
    fun `auth loss marks queued records AUTH_REQUIRED and re-auth resumes them`() = runBlocking {
        val behavior = FakeProviderBehavior().apply { uploadDelayMs = 500 }
        val first = newRecord(SHA_A)
        startEngine(behavior, maxConcurrency = 1)
        awaitState(first, BackupState.UPLOADING)
        val second = newRecord(SHA_B)

        provider().setAuthState(ProviderAuthState.SignedOut)
        awaitState(first, BackupState.AUTH_REQUIRED)
        awaitState(second, BackupState.AUTH_REQUIRED)

        // Wait for the in-flight fake upload to finish before re-queuing.
        delay(600)
        behavior.uploadDelayMs = 0
        transactions.requeueAuthRequired(TARGET_ID)
        provider().setAuthState(ProviderAuthState.Ready)
        awaitState(first, BackupState.BACKED_UP)
        awaitState(second, BackupState.BACKED_UP)
    }

    private suspend fun newRecord(sha256: String = SHA_A): Long {
        val recordId = checkNotNull(
            transactions.enqueueBackup(
                ContentBlobEntity(
                    sha256 = sha256,
                    sizeBytes = 8,
                    mimeType = "image/jpeg",
                    firstSeenAtMs = clock.nowMs(),
                ),
                TARGET_ID,
            ),
        )
        return recordId
    }

    private fun startEngine(
        behavior: FakeProviderBehavior = FakeProviderBehavior(),
        maxConcurrency: Int = 2,
    ) {
        val fake = FakeBackupProvider(behavior, clock)
        provider = fake
        engine = UploadEngine(
            database = database,
            transactions = transactions,
            provider = fake,
            stager = stager,
            clock = clock,
            faults = FaultInjector(killProcess = { error("KILL_PROCESS must not run in tests") }),
            scope = scope,
            maxConcurrency = maxConcurrency,
            pollIntervalMs = 10,
        ).also(UploadEngine::start)
    }

    private fun engine(): UploadEngine = checkNotNull(engine)

    private fun provider(): FakeBackupProvider = checkNotNull(provider)

    private fun records() = database.backupRecordDao()

    private fun attempts() = database.uploadAttemptDao()

    private suspend fun awaitState(recordId: Long, state: BackupState) =
        withTimeout(5_000) {
            while (records().findById(recordId)?.state != state) delay(5)
        }

    private class RecordingStager(private val directory: File) : UploadStager {
        val cleaned = ConcurrentLinkedQueue<File>()

        override suspend fun stage(blobSha256: String): StageOutcome {
            val file = File(directory, "stage-${blobSha256.take(8)}.bin")
            file.writeBytes(ByteArray(8) { 1 })
            val thumbnail = File(directory, "thumb-${blobSha256.take(8)}.jpg")
            thumbnail.writeBytes(ByteArray(4) { 2 })
            return StageOutcome.Ready(
                file = file,
                sha256 = blobSha256,
                sizeBytes = file.length(),
                mimeType = "image/jpeg",
                displayName = "IMG.jpg",
                timestampMs = 1_000,
                width = 4,
                height = 3,
                durationMs = null,
                album = "Camera",
                thumbnail = thumbnail,
                thumbnailWidth = 4,
                thumbnailHeight = 3,
            )
        }

        override fun cleanup(file: File) {
            cleaned += file
            file.delete()
        }
    }

    private companion object {
        const val TARGET_ID = "target-1"
        val SHA_A = "a".repeat(64)
        val SHA_B = "b".repeat(64)
    }
}
