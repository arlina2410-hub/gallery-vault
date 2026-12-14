package com.example.gallerypoc.core.backup.restore

import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.fault.FaultPoint
import com.example.gallerypoc.core.backup.fault.InjectedFaultException
import com.example.gallerypoc.core.backup.provider.BackupStorageProvider
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.RestoreTransactions
import com.example.gallerypoc.core.media.StreamingSha256
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.RestoreState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Minimal Phase 0 restore engine (PRD §7.2): download to app-private staging, stream SHA-256 and
 * compare with `content_blobs.sha256`, then hand the verified bytes to a [RestoreSink].
 *
 * Only `remote_message_id` / `remote_file_unique_id` are persisted on the record; the provider
 * re-resolves TDLib file ids with `getMessage` after a wipe (PRD §8.5). Originals are never
 * inserted into `MediaStore` here.
 */
class RestoreEngine(
    private val database: GalleryDatabase,
    private val transactions: RestoreTransactions,
    private val provider: BackupStorageProvider,
    private val sink: RestoreSink,
    private val stagingDir: File,
    private val injector: FaultInjector = FaultInjector(),
) {
    suspend fun enqueue(
        recordId: Long,
        displayName: String,
        relativePath: String = "Restored/",
    ): Long? = transactions.enqueue(recordId, displayName, relativePath)

    /** Runs one job to a terminal or retryable state and returns the persisted state. */
    suspend fun run(restoreId: Long): RestoreState = withContext(Dispatchers.IO) {
        val initial = transactions.find(restoreId) ?: return@withContext RestoreState.FAILED_PERMANENT
        if (initial.state in TERMINAL_STATES) return@withContext initial.state

        val record = database.backupRecordDao().findById(initial.recordId)
            ?: return@withContext fail(restoreId, RestoreState.FAILED_PERMANENT, "backup record missing")
        val blob = database.contentBlobDao().find(record.blobSha256)
            ?: return@withContext fail(restoreId, RestoreState.FAILED_PERMANENT, "blob missing")
        val messageId = record.remoteMessageId
            ?: return@withContext fail(restoreId, RestoreState.FAILED_PERMANENT, "remote message missing")

        if (initial.state == RestoreState.FAILED_RETRYABLE) {
            transactions.advance(restoreId, RestoreState.PENDING)
                ?: return@withContext currentState(restoreId)
        }
        val job = transactions.begin(restoreId, File(stagingDir, "restore-$restoreId.part").absolutePath)
            ?: return@withContext currentState(restoreId)
        val staging = File(
            job.stagingPath ?: return@withContext fail(
                restoreId,
                RestoreState.FAILED_RETRYABLE,
                "staging path missing",
            ),
        )

        if (!stagingDir.isDirectory && !stagingDir.mkdirs()) {
            return@withContext fail(restoreId, RestoreState.FAILED_RETRYABLE, "staging directory unavailable")
        }

        try {
            injector.trigger(FaultPoint.DURING_DOWNLOAD)
            provider.download(
                RemoteRef(messageId, record.remoteFileUniqueId, record.remoteThumbUniqueId),
                staging,
            ) { /* Progress is persisted after the download; the sink still streams. */ }
            transactions.progress(restoreId, staging.length())

            transactions.advance(restoreId, RestoreState.VERIFYING_HASH)
                ?: return@withContext currentState(restoreId)
            val actual = StreamingSha256.hash(staging)
            if (!actual.equals(blob.sha256, ignoreCase = true)) {
                staging.delete()
                return@withContext fail(restoreId, RestoreState.FAILED_RETRYABLE, "SHA-256 mismatch")
            }

            transactions.advance(restoreId, RestoreState.RESOLVING_CONFLICT)
                ?: return@withContext currentState(restoreId)
            transactions.advance(restoreId, RestoreState.INSERTING)
                ?: return@withContext currentState(restoreId)

            injector.trigger(FaultPoint.DURING_RESTORE_INSERT)
            val inserted = sink.insert(staging, job.targetDisplayName, job.targetRelativePath)
            transactions.complete(restoreId, inserted.finalDisplayName, inserted.contentUri)
                ?.state ?: currentState(restoreId)
        } catch (cancelled: CancellationException) {
            staging.delete()
            throw cancelled
        } catch (_: InjectedFaultException) {
            staging.delete()
            fail(restoreId, RestoreState.FAILED_RETRYABLE, "injected restore fault")
        } catch (_: ProviderException) {
            staging.delete()
            fail(restoreId, RestoreState.FAILED_RETRYABLE, "download failed")
        } catch (_: IOException) {
            staging.delete()
            fail(restoreId, RestoreState.FAILED_RETRYABLE, "staging I/O error")
        } catch (_: Throwable) {
            staging.delete()
            fail(restoreId, RestoreState.FAILED_RETRYABLE, "restore failed")
        }
    }

    private suspend fun fail(restoreId: Long, target: RestoreState, message: String): RestoreState =
        transactions.fail(restoreId, target, message)?.state ?: currentState(restoreId)

    private suspend fun currentState(restoreId: Long): RestoreState =
        transactions.find(restoreId)?.state ?: RestoreState.FAILED_PERMANENT

    private companion object {
        val TERMINAL_STATES = setOf(
            RestoreState.COMPLETED,
            RestoreState.FAILED_PERMANENT,
            RestoreState.CANCELLED,
        )
    }
}
