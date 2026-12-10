package com.example.gallerypoc.core.database

import androidx.room.Room
import com.example.gallerypoc.core.database.entity.BackupRecordEntity
import com.example.gallerypoc.core.database.entity.BackupTargetEntity
import com.example.gallerypoc.core.database.entity.ContentBlobEntity
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.database.entity.UploadAttemptEntity
import com.example.gallerypoc.core.model.AttemptOutcome
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.EncryptionMode
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import com.example.gallerypoc.core.model.TargetStatus
import org.robolectric.RuntimeEnvironment

internal const val TEST_TARGET_ID = "target-1"
internal val TEST_SHA_A = "a".repeat(64)
internal val TEST_SHA_B = "b".repeat(64)

internal fun openInMemoryDatabase(): GalleryDatabase =
    Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        GalleryDatabase::class.java,
    ).allowMainThreadQueries().build()

internal fun testTarget(
    targetId: String = TEST_TARGET_ID,
    accountIdentifier: String = "user-1",
    destinationChatId: String? = null,
    status: TargetStatus = TargetStatus.ACTIVE,
    providerType: String = "fake",
): BackupTargetEntity = BackupTargetEntity(
    targetId = targetId,
    providerType = providerType,
    accountIdentifier = accountIdentifier,
    destinationType = DestinationType.SAVED_MESSAGES,
    destinationChatId = destinationChatId,
    isActive = true,
    status = status,
    encryptionMode = EncryptionMode.NONE_DISCLOSED,
)

internal fun testBlob(
    sha256: String = TEST_SHA_A,
    sizeBytes: Long = 1_024,
): ContentBlobEntity = ContentBlobEntity(
    sha256 = sha256,
    sizeBytes = sizeBytes,
    mimeType = "image/jpeg",
    firstSeenAtMs = 1,
)

internal fun testRecord(
    targetId: String = TEST_TARGET_ID,
    blobSha256: String = TEST_SHA_A,
    state: BackupState = BackupState.QUEUED,
    remoteMessageId: Long? = null,
    updatedAtMs: Long = 1,
): BackupRecordEntity = BackupRecordEntity(
    targetId = targetId,
    blobSha256 = blobSha256,
    state = state,
    remoteMessageId = remoteMessageId,
    updatedAtMs = updatedAtMs,
)

internal fun testAttempt(
    recordId: Long,
    clientTxId: String = "tx-1",
    attemptNo: Int = 1,
    outcome: AttemptOutcome = AttemptOutcome.IN_FLIGHT,
): UploadAttemptEntity = UploadAttemptEntity(
    recordId = recordId,
    attemptNo = attemptNo,
    clientTxId = clientTxId,
    stagedFilePath = "/staging/a",
    stagedSha256 = TEST_SHA_A,
    stagedBytes = 1_024,
    startedAtMs = 1,
    outcome = outcome,
)

internal fun testMedia(
    mediaStoreId: Long = 1,
    blobSha256: String? = TEST_SHA_A,
    sourceStatus: SourceStatus = SourceStatus.PRESENT,
): LocalMediaEntity = LocalMediaEntity(
    volumeName = "external_primary",
    mediaStoreId = mediaStoreId,
    contentUri = "content://media/external_primary/file/$mediaStoreId",
    relativePath = "DCIM/Camera/",
    displayName = "IMG_$mediaStoreId.jpg",
    mimeType = "image/jpeg",
    mediaType = MediaType.PHOTO,
    sizeBytes = 1_024,
    dateModifiedSec = 1,
    generationModified = 1,
    sortTimeMs = 1,
    bucketId = "1",
    bucketName = "Camera",
    hashStatus = HashStatus.DONE,
    fingerprint = "1024|1|1",
    backupIntent = BackupIntent.DEFAULT,
    sourceStatus = sourceStatus,
)
