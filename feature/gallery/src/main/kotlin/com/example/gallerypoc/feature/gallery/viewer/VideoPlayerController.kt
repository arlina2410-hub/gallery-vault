package com.example.gallerypoc.feature.gallery.viewer

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.feature.gallery.timeline.MediaKey

/**
 * One ExoPlayer reused across every video page of a viewer session. It is created lazily on the
 * first video, kept while paging, and released on lifecycle stop / viewer close.
 *
 * Playback starts muted. ExoPlayer owns audio-focus handling through `setAudioAttributes(...,
 * handleAudioFocus = true)` and pauses when the audio route becomes noisy.
 */
class VideoPlayerController(context: Context) {
    private val appContext: Context = context.applicationContext

    var player: ExoPlayer? by mutableStateOf(null)
        private set
    var boundKey: MediaKey? by mutableStateOf(null)
        private set
    var isActive: Boolean by mutableStateOf(false)
        private set
    var muted: Boolean by mutableStateOf(true)
        private set
    var speed: Float by mutableStateOf(PlaybackSpeeds.NORMAL)
        private set

    fun onStart() {
        isActive = true
    }

    fun onStop() {
        isActive = false
        releasePlayer()
    }

    fun onPause() {
        player?.let { if (it.isPlaying) it.pause() }
    }

    fun bind(entity: LocalMediaEntity) {
        if (!isActive) return
        val exo = ensurePlayer() ?: return
        val key = entity.mediaKey
        if (boundKey == key) return
        boundKey = key
        exo.setMediaItem(MediaItem.fromUri(entity.contentUri))
        exo.prepare()
        exo.playWhenReady = true
    }

    fun unbind(expectedKey: MediaKey? = null) {
        if (expectedKey != null && boundKey != expectedKey) return
        boundKey = null
        player?.let {
            it.pause()
            it.clearMediaItems()
        }
    }

    fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) {
            exo.pause()
        } else {
            if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0L)
            exo.play()
        }
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun toggleMute() {
        muted = !muted
        player?.volume = if (muted) 0f else 1f
    }

    fun setPlaybackSpeed(newSpeed: Float) {
        speed = newSpeed
        player?.setPlaybackSpeed(newSpeed)
    }

    fun release() {
        isActive = false
        releasePlayer()
    }

    private fun ensurePlayer(): ExoPlayer? {
        if (!isActive) return null
        player?.let { return it }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val exo = ExoPlayer.Builder(appContext)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.volume = if (muted) 0f else 1f
        exo.setPlaybackSpeed(speed)
        player = exo
        return exo
    }

    private fun releasePlayer() {
        boundKey = null
        player?.let {
            it.pause()
            it.release()
        }
        player = null
        muted = true
        speed = PlaybackSpeeds.NORMAL
    }
}

@Composable
internal fun rememberVideoPlayerController(): VideoPlayerController {
    val context = LocalContext.current
    val controller = remember(context) { VideoPlayerController(context.applicationContext) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> controller.onStart()
                Lifecycle.Event.ON_PAUSE -> controller.onPause()
                Lifecycle.Event.ON_STOP -> controller.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            controller.onStart()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
        }
    }
    return controller
}
