package com.example.gallerypoc.core.media

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.entity.BackupTargetEntity
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.EncryptionMode
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.core.model.TargetStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class PickedMediaEnqueuerInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun pickedPhotoBecomesQueuedWithTheHashedBlob() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, GalleryDatabase::class.java).build()
        try {
            val targetId = "target-picker-test"
            database.backupTargetDao().insert(
                BackupTargetEntity(
                    targetId = targetId,
                    providerType = "telegram",
                    accountIdentifier = "42",
                    destinationType = DestinationType.SAVED_MESSAGES,
                    destinationChatId = null,
                    isActive = true,
                    status = TargetStatus.ACTIVE,
                    encryptionMode = EncryptionMode.NONE_DISCLOSED,
                ),
            )
            val bytes = ByteArray(500_000) { (it % 241).toByte() }
            val source = File(context.cacheDir, "picked-photo.jpg").apply { writeBytes(bytes) }
            val expectedSha = StreamingSha256.hash(ByteArrayInputStream(bytes))
            val enqueuer = PickedMediaEnqueuer(context.contentResolver, database, SystemClock)

            val first = enqueuer.enqueue(Uri.fromFile(source), targetId)

            assertTrue(first is EnqueueOutcome.Queued)
            val queued = first as EnqueueOutcome.Queued
            assertEquals(expectedSha, queued.sha256)
            assertTrue(queued.newRecord)
            assertEquals(bytes.size.toLong(), queued.sizeBytes)
            assertEquals(bytes.size.toLong(), database.contentBlobDao().find(expectedSha)?.sizeBytes)
            val record = database.backupRecordDao().findByTargetAndBlob(targetId, expectedSha)
            assertEquals(BackupState.QUEUED, record?.state)

            val second = enqueuer.enqueue(Uri.fromFile(source), targetId)

            assertTrue(second is EnqueueOutcome.Queued)
            assertFalse((second as EnqueueOutcome.Queued).newRecord)
            assertEquals(1, database.backupRecordDao().listByTarget(targetId).size)
            assertTrue(source.isFile)
        } finally {
            database.close()
        }
    }
}
