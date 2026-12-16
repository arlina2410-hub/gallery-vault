package com.example.gallerypoc.core.media

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Triggers [MediaIndexer] on app start, activity resume, permission/selection changes and a
 * debounced MediaStore [ContentObserver]. Requests are conflated so a burst of MediaStore changes
 * runs one sync; [MediaIndexer] serializes overlapping runs.
 */
class MediaIndexCoordinator(
    context: Context,
    private val indexer: MediaIndexer,
    private val scope: CoroutineScope,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
) {
    private val appContext: Context = context.applicationContext
    private val requests = Channel<SyncReason>(Channel.CONFLATED)
    private var collectJob: Job? = null
    private var debounceJob: Job? = null
    private var observerRegistered = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleContentChange()
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleContentChange()
        }
    }

    fun start() {
        if (collectJob == null) {
            collectJob = scope.launch {
                for (reason in requests) {
                    try {
                        indexer.sync(reason)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // The next start/resume/change trigger retries; no paths or names in logs.
                    }
                }
            }
        }
        if (!observerRegistered) {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                true,
                observer,
            )
            observerRegistered = true
        }
        requests.trySend(SyncReason.START)
    }

    fun onResume() {
        requests.trySend(SyncReason.RESUME)
    }

    /** Call after a media permission or partial-selection result changes visible files. */
    fun onPermissionChanged() {
        requests.trySend(SyncReason.PERMISSION_CHANGED)
    }

    private fun scheduleContentChange() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            requests.trySend(SyncReason.CONTENT_CHANGED)
        }
    }

    fun stop() {
        if (observerRegistered) {
            appContext.contentResolver.unregisterContentObserver(observer)
            observerRegistered = false
        }
        debounceJob?.cancel()
        debounceJob = null
        collectJob?.cancel()
        collectJob = null
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 750L
    }
}
