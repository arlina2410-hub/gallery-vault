package com.example.gallerypoc.core.backup.upload

import com.example.gallerypoc.core.backup.codec.CaptionV1
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.fault.FaultPoint
import com.example.gallerypoc.core.backup.fault.InjectedFaultException
import com.example.gallerypoc.core.backup.fault.toProviderError
import com.example.gallerypoc.core.backup.provider.BackupStorageProvider
import com.example.gallerypoc.core.backup.provider.CancellationResult
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderEvent
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.UploadRequest
import com.example.gallerypoc.core.database.BackupTransactions
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.entity.BackupRecordEntity
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.ClassifiedError
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.ErrorClassifier
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import com.example.gallerypoc.core.model.RemoteRef
import com.example.gallerypoc.core.model.StageOutcome
import com.example.gallerypoc.core.model.UploadStager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Engine run state; [PAUSED] stops new staging starts but lets running uploads finish (PRD §7.1). */
enum class UploadEngineMode {
    STOPPED,
    RUNNING,
    PAUSED,
}

/**
 * PRD §8.2 upload pipeline. One pass drains the due records with bounded concurrency, while the
 * provider-event collector commits acks and failures independently of the worker that sent them.
 */
class UploadEngine(
    private val database: GalleryDatabase,
    private val transactions: BackupTransactions,
    private val provider: BackupStorageProvider,
    private val stager: UploadStager,
    private val clock: Clock,
    private val faults: FaultInjector,
    private val scope: CoroutineScope,
    maxConcurrency: Int = 2,
    private val pollIntervalMs: Long = 2_000,
    private val classifier: ErrorClassifier = ErrorClassifier(clock),
) {
    private val records = database.backupRecordDao()
    private val blobs = database.contentBlobDao()
    private val targets = database.backupTargetDao()
    private val attempts = database.uploadAttemptDao()

    private val permits = Semaphore(maxConcurrency.coerceAtLeast(1))
    private val largeFileMutex = Mutex()
    private val activeTxIds = ConcurrentHashMap.newKeySet<String>()
    private val stagedByTx = ConcurrentHashMap<String, File>()
    private val thumbnailByTx = ConcurrentHashMap<String, File>()

    private val _mode = MutableStateFlow(UploadEngineMode.STOPPED)
    val mode: StateFlow<UploadEngineMode> = _mode.asStateFlow()

    /** Live bytes reported by the provider, keyed by `client_tx_id`; lost on process death. */
    private val _progress = MutableStateFlow<Map<String, Long>>(emptyMap())
    val progress: StateFlow<Map<String, Long>> = _progress.asStateFlow()

    private var loopJob: Job? = null
    private var eventJob: Job? = null
    private var authJob: Job? = null

    fun start() {
        if (loopJob?.isActive == true) return
        _mode.value = UploadEngineMode.RUNNING
        // Subscribe before the drain loop may call sendMessage (PRD §8.2 step 4).
        eventJob = scope.launch(start = CoroutineStart.UNDISPATCHED) { collectProviderEvents() }
        authJob = scope.launch(start = CoroutineStart.UNDISPATCHED) { collectAuthLoss() }
        loopJob = scope.launch {
            while (isActive) {
                if (_mode.value == UploadEngineMode.RUNNING) runOnce()
                delay(pollIntervalMs)
            }
        }
    }

    fun stop() {
        loopJob?.cancel()
        eventJob?.cancel()
        authJob?.cancel()
        loopJob = null
        eventJob = null
        authJob = null
        _mode.value = UploadEngineMode.STOPPED
    }

    /** Pause stops new starts; uploads already handed to the provider finish (PRD §7.1). */
    fun pause() {
        if (_mode.value == UploadEngineMode.RUNNING) _mode.value = UploadEngineMode.PAUSED
    }

    fun resume() {
        if (_mode.value == UploadEngineMode.PAUSED) {
            _mode.value = UploadEngineMode.RUNNING
            scope.launch { runOnce() }
        }
    }

    /**
     * PRD §7.1 pause-now. Staged bytes are deleted only after the provider confirms cancellation
     * or completion; an ambiguous answer keeps them for startup reconciliation.
     */
    suspend fun pauseNow() {
        _mode.value = UploadEngineMode.PAUSED
        for (txId in activeTxIds.toList()) {
            val result = try {
                provider.cancel(txId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                CancellationResult.Ambiguous
            }
            when (result) {
                CancellationResult.Confirmed -> {
                    transactions.markCancelled(txId)
                    cleanup(txId)
                }
                is CancellationResult.Completed -> {
                    val ref = result.remoteRef
                    if (ref != null) {
                        transactions.commitAck(txId, ref)
                        cleanup(txId)
                    } else {
                        // Finished remotely but without a durable ref: adopt it on restart.
                        transactions.markReconciliationRequired(txId)
                    }
                }
                CancellationResult.Ambiguous -> transactions.markReconciliationRequired(txId)
            }
            activeTxIds.remove(txId)
            _progress.value = _progress.value - txId
        }
    }

    /** Manual retry from the harness; legal only from a retryable or attention state. */
    suspend fun retry(recordId: Long): Boolean {
        val ok = transactions.makeRetryDue(recordId)
        if (ok && _mode.value == UploadEngineMode.RUNNING) scope.launch { runOnce() }
        return ok
    }

    /**
     * One bounded-concurrency pass over the records that are due now. Public so the harness and
     * tests can drain deterministically while the periodic loop is stopped.
     */
    suspend fun runOnce(): Int = coroutineScope {
        if (_mode.value != UploadEngineMode.RUNNING) return@coroutineScope 0
        if (provider.authState.value !is ProviderAuthState.Ready) return@coroutineScope 0

        val due = records.listDue(clock.nowMs())
        due.map { record ->
            async {
                permits.withPermit {
                    val blob = blobs.find(record.blobSha256) ?: return@withPermit false
                    if (blob.sizeBytes > LARGE_FILE_BYTES) {
                        largeFileMutex.withLock { process(record.recordId) }
                    } else {
                        process(record.recordId)
                    }
                }
            }
        }.awaitAll().count { it }
    }

    private suspend fun process(recordId: Long): Boolean {
        if (_mode.value != UploadEngineMode.RUNNING) return false
        val current = records.findById(recordId) ?: return false
        val record = if (current.state == BackupState.RATE_LIMITED ||
            current.state == BackupState.FAILED_RETRYABLE ||
            current.state == BackupState.NEEDS_ATTENTION
        ) {
            if (!transactions.makeRetryDue(recordId)) return false
            records.findById(recordId) ?: return false
        } else {
            current
        }
        if (record.state != BackupState.QUEUED) return false
        if (!transactions.beginStaging(recordId)) return false

        val staged = stager.stage(record.blobSha256)
        when (staged) {
            StageOutcome.SourceMissing -> {
                transactions.transitionTo(recordId, BackupState.LOCAL_SOURCE_MISSING)
                return false
            }
            StageOutcome.SourceChanged -> {
                transactions.transitionTo(recordId, BackupState.QUEUED)
                return false
            }
            StageOutcome.LowStorage -> {
                failPreUpload(recordId, classifiedLowStorage(record))
                return false
            }
            is StageOutcome.Failed -> {
                failPreUpload(recordId, classify(stagingError(staged.reason), record))
                return false
            }
            is StageOutcome.Ready -> return upload(record, staged)
        }
    }

    private suspend fun upload(record: BackupRecordEntity, staged: StageOutcome.Ready): Boolean {
        try {
            faults.trigger(FaultPoint.AFTER_STAGING_BEFORE_BEGIN_UPLOAD)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (injected: InjectedFaultException) {
            stager.cleanup(staged.file)
            staged.thumbnail?.let(stager::cleanup)
            failPreUpload(record.recordId, classify(injected.toProviderError(), record))
            return false
        }

        val txId = UUID.randomUUID().toString()
        val caption = CaptionV1Codec.encode(
            CaptionV1(
                txId = txId,
                blobSha256 = record.blobSha256,
                sizeBytes = staged.sizeBytes,
                timestampMs = staged.timestampMs,
                width = staged.width,
                height = staged.height,
                durationMs = staged.durationMs,
                mimeType = staged.mimeType,
                album = staged.album,
                displayName = staged.displayName,
            ),
        )
        val attemptId = transactions.beginUpload(
            recordId = record.recordId,
            clientTxId = txId,
            stagedFilePath = staged.file.absolutePath,
            stagedSha256 = staged.sha256,
            stagedBytes = staged.sizeBytes,
        ) ?: run {
            stager.cleanup(staged.file)
            staged.thumbnail?.let(stager::cleanup)
            return false
        }
        check(attemptId > 0)
        stagedByTx[txId] = staged.file
        staged.thumbnail?.let { thumbnailByTx[txId] = it }
        activeTxIds += txId
        _progress.value = _progress.value + (txId to 0L)

        try {
            faults.trigger(FaultPoint.AFTER_BEGIN_UPLOAD_BEFORE_SEND)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (injected: InjectedFaultException) {
            handleFailure(txId, injected.toProviderError())
            return false
        }

        return try {
            provider.upload(
                UploadRequest(
                    txId = txId,
                    blobSha256 = record.blobSha256,
                    source = staged.file,
                    sizeBytes = staged.sizeBytes,
                    mimeType = staged.mimeType,
                    displayName = staged.displayName,
                    caption = caption,
                    thumbnail = staged.thumbnail,
                    thumbnailWidth = staged.thumbnailWidth,
                    thumbnailHeight = staged.thumbnailHeight,
                ),
            )
            try {
                faults.trigger(FaultPoint.AFTER_TD_SEND_BEFORE_DB_COMMIT)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: InjectedFaultException) {
                // The send may exist remotely while the DB write does not: reconcile, never re-send.
                transactions.markReconciliationRequired(txId)
                activeTxIds.remove(txId)
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ProviderException) {
            handleFailure(txId, error.error)
            false
        } catch (_: Throwable) {
            handleFailure(txId, ProviderError(null, "upload failed", ProviderErrorKind.UNKNOWN))
            false
        }
    }

    private suspend fun collectProviderEvents() {
        provider.events.collect { event ->
            when (event) {
                is ProviderEvent.Progress -> {
                    _progress.value = _progress.value + (event.txId to event.bytesUploaded)
                }
                is ProviderEvent.Acked -> handleAck(event.txId, event.remoteRef)
                is ProviderEvent.Failed -> handleFailure(event.txId, event.error)
            }
        }
    }

    private suspend fun handleAck(txId: String, remoteRef: RemoteRef) {
        try {
            faults.trigger(FaultPoint.BEFORE_ACK_COMMIT)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: InjectedFaultException) {
            // The remote message exists but the ack write does not: startup recovery adopts it.
            transactions.markReconciliationRequired(txId)
            activeTxIds.remove(txId)
            _progress.value = _progress.value - txId
            return
        }
        transactions.commitAck(txId, remoteRef)
        cleanup(txId)
        activeTxIds.remove(txId)
        _progress.value = _progress.value - txId
    }

    private suspend fun handleFailure(txId: String, error: ProviderError) {
        val attempt = attempts.findByTx(txId)
        if (attempt == null) {
            activeTxIds.remove(txId)
            cleanup(txId)
            return
        }
        val record = records.findById(attempt.recordId)
        val classified = if (record == null) {
            ClassifiedError(BackupState.FAILED_RETRYABLE, retryCount = 0)
        } else {
            classify(error, record)
        }
        transactions.markFailure(txId, classified)
        if (error.kind == ProviderErrorKind.AUTHORIZATION) transactions.markAuthRequiredForAll()
        cleanup(txId)
        activeTxIds.remove(txId)
        _progress.value = _progress.value - txId
    }

    private suspend fun failPreUpload(recordId: Long, classified: ClassifiedError) {
        transactions.markPreUploadFailure(recordId, classified)
    }

    private suspend fun classify(error: ProviderError, record: BackupRecordEntity): ClassifiedError =
        classifier.classify(
            error = error,
            destination = targets.find(record.targetId)?.destinationType
                ?: DestinationType.SAVED_MESSAGES,
            fileSizeBytes = blobs.find(record.blobSha256)?.sizeBytes ?: 0L,
            sizeLimitBytes = provider.capabilities.maxFileBytes,
            priorRetries = record.retryCount,
        )

    private fun classifiedLowStorage(record: BackupRecordEntity): ClassifiedError =
        ClassifiedError(
            state = BackupState.PAUSED_CONSTRAINTS,
            retryCount = record.retryCount,
            pauseReason = com.example.gallerypoc.core.model.PauseReason.LOW_STORAGE,
        )

    private fun stagingError(reason: String): ProviderError =
        ProviderError(code = null, message = reason, kind = ProviderErrorKind.STAGING_IO)

    private suspend fun cleanup(txId: String) {
        stagedByTx.remove(txId)?.let(stager::cleanup)
        thumbnailByTx.remove(txId)?.let(stager::cleanup)
        val path = attempts.findByTx(txId)?.stagedFilePath ?: return
        stager.cleanup(File(path))
    }

    private suspend fun collectAuthLoss() {
        var wasReady = false
        provider.authState.collect { state ->
            val ready = state is ProviderAuthState.Ready
            // Only losing a working session is a bulk event; the initial sign-in is not.
            if (wasReady && !ready) transactions.markAuthRequiredForAll()
            wasReady = ready
        }
    }

    private companion object {
        const val LARGE_FILE_BYTES: Long = 512L * 1024 * 1024
    }
}
