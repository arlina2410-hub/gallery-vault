package com.example.gallerypoc.core.database

import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.FakeClock
import com.example.gallerypoc.core.model.TargetStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomBackupTargetRegistrarTest {
    private lateinit var db: GalleryDatabase
    private lateinit var registrar: RoomBackupTargetRegistrar

    @Before
    fun setUp() {
        db = openInMemoryDatabase()
        registrar = RoomBackupTargetRegistrar(db, FakeClock(1))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun accountChangeDeactivatesOldTargetAndCreatesNewOne() = runBlocking {
        db.backupTargetDao().insert(
            testTarget(accountIdentifier = "old-account", providerType = "telegram"),
        )

        registrar.activateTarget("telegram", "new-account", DestinationType.SAVED_MESSAGES, "42")

        val old = db.backupTargetDao().find(TEST_TARGET_ID)
        assertNotNull(old)
        assertFalse(old!!.isActive)
        assertEquals(TargetStatus.INACTIVE_ACCOUNT_CHANGED, old.status)

        val new = db.backupTargetDao().findByAccount("telegram", "new-account", DestinationType.SAVED_MESSAGES)
        assertNotNull(new)
        assertTrue(new!!.isActive)
        assertEquals(TargetStatus.ACTIVE, new.status)
        assertEquals("42", new.destinationChatId)
    }

    @Test
    fun repeatedAuthorizationReusesTheTarget() = runBlocking {
        registrar.activateTarget("telegram", "user-1", DestinationType.SAVED_MESSAGES, "42")
        registrar.activateTarget("telegram", "user-1", DestinationType.SAVED_MESSAGES, "42")

        assertEquals(1, db.backupTargetDao().listActive("telegram").size)
        val target = db.backupTargetDao().findByAccount("telegram", "user-1", DestinationType.SAVED_MESSAGES)
        assertNotNull(target)
        assertTrue(target!!.isActive)
    }

    @Test
    fun switchingBackReactivatesTheOldTarget() = runBlocking {
        db.backupTargetDao().insert(
            testTarget(accountIdentifier = "old-account", providerType = "telegram"),
        )
        registrar.activateTarget("telegram", "new-account", DestinationType.SAVED_MESSAGES, "42")
        registrar.activateTarget("telegram", "old-account", DestinationType.SAVED_MESSAGES, "7")

        val reactivated = db.backupTargetDao().find(TEST_TARGET_ID)
        assertNotNull(reactivated)
        assertTrue(reactivated!!.isActive)
        assertEquals(TargetStatus.ACTIVE, reactivated.status)
        assertEquals("7", reactivated.destinationChatId)
        assertEquals(1, db.backupTargetDao().listActive("telegram").size)
    }

    @Test
    fun reauthorizingSameAccountRequeuesAuthRequiredRecords() = runBlocking {
        registrar.activateTarget("telegram", "user-1", DestinationType.SAVED_MESSAGES, "42")
        val target = checkNotNull(
            db.backupTargetDao().findByAccount("telegram", "user-1", DestinationType.SAVED_MESSAGES),
        )
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_A))
        db.contentBlobDao().insertIgnore(testBlob(TEST_SHA_B))
        val authLostId = db.backupRecordDao().insert(
            testRecord(targetId = target.targetId, blobSha256 = TEST_SHA_A, state = BackupState.AUTH_REQUIRED),
        )
        val backedUpId = db.backupRecordDao().insert(
            testRecord(targetId = target.targetId, blobSha256 = TEST_SHA_B, state = BackupState.BACKED_UP),
        )

        registrar.activateTarget("telegram", "user-1", DestinationType.SAVED_MESSAGES, "42")

        assertEquals(BackupState.QUEUED, db.backupRecordDao().findById(authLostId)?.state)
        assertEquals(BackupState.BACKED_UP, db.backupRecordDao().findById(backedUpId)?.state)
    }
}
