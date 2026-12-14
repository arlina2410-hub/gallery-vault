package com.example.gallerypoc.core.backup.restore

import androidx.room.Room
import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.fault.FaultAction
import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.fault.FaultPoint
import com.example.gallerypoc.core.backup.provider.RemoteLookup
import com.example.gallerypoc.core.backup.provider.UploadRequest
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.RestoreTransactions
import com.example.gallerypoc.core.database.entity.BackupRecordEntity
import com.example.gallerypoc.core.database.entity.BackupTargetEntity
import com.example.gallerypoc.core.database.entity.ContentBlobEntity
import com.example.gallerypoc.core.media.StreamingSha256
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.EncryptionMode
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.RestoreState
import com.example.gallerypoc.core.model.TargetStatus
import com.example.gallerypoc.provider.fake.FakeBackupProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class RestoreEngineTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var database: GalleryDatabase
    private lateinit var provider: FakeBackupProvider
    private lateinit var engine: RestoreEngine
    private lateinit var restoredDir: File
    private lateinit var stagingDir: File
    private val clock = FakeClock(1_000)

    @Before
    fun setUp() = runBlocking<Unit> {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            GalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        restoredDir = temporaryFolder.newFolder("restored")
        stagingDir = temporaryFolder.newFolder("staging")
        provider = FakeBackupProvider(clock = clock)
        engine = RestoreEngine(
            database = database,
            transactions = RestoreTransactions(database, clock),
            provider = provider,
            sink = AppPrivateRestoreSink(restoredDir),
            stagingDir = stagingDir,
            injector = FaultInjector(killProcess = { error("KILL_PROCESS must not run in tests") }),
        )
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
        database.close()
    }

    @Test
    fun `verified restore moves bytes into the app-private restored folder`() = runBlocking {
        val bytes = ByteArray(4_096) { (it % 251).toByte() }
        val sha256 = StreamingSha256.hash(bytes.inputStream())
        val recordId = backedUpRecord(bytes, sha256, sha256)

        val restoreId = checkNotNull(engine.enqueue(recordId, "photo.jpg"))
        val state = engine.run(restoreId)

        assertEquals(RestoreState.COMPLETED, state)
        val restored = restoredDir.listFiles().orEmpty().single()
        assertEquals(sha256, StreamingSha256.hash(restored))
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
        val job = checkNotNull(database.restoreJobDao().find(restoreId))
        assertTrue(job.restoredContentUri.orEmpty().startsWith("file:"))
        assertEquals("photo.jpg", job.finalDisplayName)
    }

    @Test
    fun `hash mismatch deletes staging and fails retryable`() = runBlocking {
        val bytes = ByteArray(4_096) { (it % 251).toByte() }
        val actual = StreamingSha256.hash(bytes.inputStream())
        val different = "f".repeat(64)
        val recordId = backedUpRecord(bytes, actual, different)

        val restoreId = checkNotNull(engine.enqueue(recordId, "photo.jpg"))
        val state = engine.run(restoreId)

        assertEquals(RestoreState.FAILED_RETRYABLE, state)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
        assertTrue(restoredDir.listFiles().orEmpty().isEmpty())
        assertFalse(checkNotNull(database.restoreJobDao().find(restoreId)).stagingPath != null)
    }

    @Test
    fun `during-download fault leaves no staging file`() = runBlocking {
        val bytes = ByteArray(4_096) { (it % 251).toByte() }
        val sha256 = StreamingSha256.hash(bytes.inputStream())
        val recordId = backedUpRecord(bytes, sha256, sha256)
        val injector = FaultInjector(killProcess = { error("KILL_PROCESS must not run in tests") })
        injector.install(FaultPoint.DURING_DOWNLOAD, FaultAction.Throw)
        val faultyEngine = RestoreEngine(
            database = database,
            transactions = RestoreTransactions(database, clock),
            provider = provider,
            sink = AppPrivateRestoreSink(restoredDir),
            stagingDir = stagingDir,
            injector = injector,
        )

        val restoreId = checkNotNull(faultyEngine.enqueue(recordId, "photo.jpg"))
        val state = faultyEngine.run(restoreId)

        assertEquals(RestoreState.FAILED_RETRYABLE, state)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
        assertTrue(restoredDir.listFiles().orEmpty().isEmpty())

        // FAILED_RETRYABLE must actually be retryable: the next run resumes from PENDING.
        assertEquals(RestoreState.COMPLETED, engine.run(restoreId))
        assertEquals(sha256, StreamingSha256.hash(restoredDir.listFiles().orEmpty().single()))
    }

    private suspend fun backedUpRecord(
        bytes: ByteArray,
        captionSha256: String,
        blobSha256: String,
    ): Long {
        val source = temporaryFolder.newFile("source.jpg").apply { writeBytes(bytes) }
        val caption = CaptionV1Codec.encode(
            CaptionV1(
                txId = "tx-${source.name}",
                blobSha256 = captionSha256,
                sizeBytes = bytes.size.toLong(),
                timestampMs = clock.nowMs(),
                width = 4,
                height = 3,
                durationMs = null,
                mimeType = "image/jpeg",
                album = null,
                displayName = source.name,
            ),
        )
        provider.upload(
            UploadRequest(
                txId = "tx-${source.name}",
                blobSha256 = captionSha256,
                source = source,
                sizeBytes = bytes.size.toLong(),
                mimeType = "image/jpeg",
                displayName = source.name,
                caption = caption,
            ),
        )
        val ref = (provider.findByTx("tx-${source.name}", sinceMs = 0) as RemoteLookup.Found).entry.remoteRef
        database.contentBlobDao().insertIgnore(
            ContentBlobEntity(
                sha256 = blobSha256,
                sizeBytes = bytes.size.toLong(),
                mimeType = "image/jpeg",
                firstSeenAtMs = clock.nowMs(),
            ),
        )
        return database.backupRecordDao().insert(
            BackupRecordEntity(
                targetId = TARGET_ID,
                blobSha256 = blobSha256,
                state = BackupState.BACKED_UP,
                remoteMessageId = ref.messageId,
                remoteFileUniqueId = ref.fileUniqueId,
                remoteThumbUniqueId = ref.thumbUniqueId,
                remoteAcknowledgedAtMs = clock.nowMs(),
                updatedAtMs = clock.nowMs(),
            ),
        )
    }

    private companion object {
        const val TARGET_ID = "target-1"
    }
}
