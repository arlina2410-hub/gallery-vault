package com.example.gallerypoc.feature.gallery.viewer

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import kotlinx.coroutines.delay

/**
 * One video page. The shared [controller] owns the single ExoPlayer; this page binds the entity
 * only while it is the visible pager page and lifecycle-active, and unbinds on leaving.
 */
@Composable
internal fun ViewerVideoPage(
    entity: LocalMediaEntity,
    controller: VideoPlayerController,
    active: Boolean,
    chromeVisible: Boolean,
    formatter: TimelineFormatter,
    zoneId: java.time.ZoneId,
    onToggleChrome: () -> Unit,
    onOpenInAnotherApp: () -> Unit,
    sharedModifier: Modifier = Modifier,
    descriptionOverride: String? = null,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val key = entity.mediaKey

    DisposableEffect(key, active, controller.isActive) {
        if (!active || !controller.isActive) return@DisposableEffect onDispose {}
        controller.bind(entity)
        onDispose { controller.unbind(expectedKey = key) }
    }

    val player = controller.player
    var isPlaying by remember(player, key) { mutableStateOf(player?.isPlaying == true) }
    var positionMs by remember(player, key) { mutableLongStateOf(0L) }
    var durationMs by remember(player, key) {
        mutableLongStateOf(entity.durationMs?.takeIf { it > 0L } ?: 0L)
    }
    var hasError by remember(key) { mutableStateOf(false) }
    var scrubPosition by remember(key) { mutableStateOf<Float?>(null) }
    var speedMenuExpanded by remember { mutableStateOf(false) }

    DisposableEffect(player, key) {
        val exo = player ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    val duration = exo.duration
                    if (duration > 0L && duration != C.TIME_UNSET) durationMs = duration
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                hasError = true
                isPlaying = false
            }
        }
        exo.addListener(listener)
        isPlaying = exo.isPlaying
        val initialDuration = exo.duration
        if (initialDuration > 0L && initialDuration != C.TIME_UNSET) durationMs = initialDuration
        positionMs = exo.currentPosition.coerceAtLeast(0L)
        onDispose { exo.removeListener(listener) }
    }

    LaunchedEffect(player, key, active) {
        if (player == null || !active) return@LaunchedEffect
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            val duration = player.duration
            if (duration > 0L && duration != C.TIME_UNSET) durationMs = duration
            delay(POSITION_POLL_MS)
        }
    }

    val durationForUi = maxOf(durationMs, entity.durationMs ?: 0L)
    val displayPositionMs = scrubPosition?.toLong() ?: positionMs
    val videoDescription = descriptionOverride ?: if (durationForUi > 0L) {
        stringResource(
            R.string.viewer_video_description,
            formatter.tileDate(entity.sortTimeMs, zoneId),
            ViewerFacts.formatPlaybackTime(durationForUi),
        )
    } else {
        stringResource(
            R.string.library_video_description_unknown,
            formatter.tileDate(entity.sortTimeMs, zoneId),
        )
    }
    val chromeToggleLabel = stringResource(
        if (chromeVisible) R.string.viewer_hide_chrome else R.string.viewer_show_chrome,
    )
    val scrubberDescription = stringResource(R.string.viewer_scrubber)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(sharedModifier),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    PlayerView(context).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(AndroidColor.BLACK)
                        setKeepContentOnPlayerReset(true)
                        contentDescription = null
                    }
                },
                update = { view ->
                    if (view.player !== controller.player) {
                        view.player = controller.player
                    }
                },
                onRelease = { view -> view.player = null },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = chromeToggleLabel,
                    onClick = onToggleChrome,
                )
                .semantics { contentDescription = videoDescription },
        )

        if (hasError) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .semantics { liveRegion = LiveRegionMode.Polite },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.viewer_video_error),
                        style = typography.body,
                        color = colors.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(modifier = Modifier.height(spacing.sm))
                    TextButton(onClick = onOpenInAnotherApp) {
                        Text(
                            text = stringResource(R.string.viewer_open_in_another_app),
                            style = typography.label,
                            color = colors.accent,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(animationSpec = GalleryTheme.motion.fade),
            exit = fadeOut(animationSpec = GalleryTheme.motion.fade),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.04f to Color.Transparent,
                            0.16f to Color.Black.copy(alpha = 0.88f),
                            1f to Color.Black.copy(alpha = 0.94f),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.sm, vertical = spacing.sm),
            ) {
                val sliderRangeEnd = durationForUi.coerceAtLeast(1L).toFloat()
                Slider(
                    value = (scrubPosition ?: positionMs.toFloat()).coerceIn(0f, sliderRangeEnd),
                    onValueChange = { value -> scrubPosition = value },
                    onValueChangeFinished = {
                        val target = scrubPosition
                        if (target != null) {
                            val seekMs = target.toLong().coerceAtLeast(0L)
                            positionMs = seekMs
                            controller.seekTo(seekMs)
                        }
                        scrubPosition = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = scrubberDescription },
                    enabled = player != null && durationForUi > 0L,
                    valueRange = 0f..sliderRangeEnd,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.ink,
                        activeTrackColor = colors.ink,
                        inactiveTrackColor = colors.ink.copy(alpha = 0.32f),
                        disabledThumbColor = colors.inkMuted,
                        disabledActiveTrackColor = colors.inkMuted,
                        disabledInactiveTrackColor = colors.inkMuted.copy(alpha = 0.32f),
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val playPauseDescription = stringResource(
                        if (isPlaying) R.string.viewer_pause else R.string.viewer_play,
                    )
                    IconButton(
                        onClick = { controller.togglePlayPause() },
                        modifier = Modifier.semantics {
                            contentDescription = playPauseDescription
                        },
                    ) {
                        if (isPlaying) {
                            ViewerPauseIcon(
                                modifier = Modifier.size(24.dp),
                                tint = colors.ink,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = colors.ink,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }

                    val muted = controller.muted
                    val muteDescription = stringResource(
                        if (muted) R.string.viewer_unmute else R.string.viewer_mute,
                    )
                    val muteState = stringResource(
                        if (muted) R.string.viewer_muted_state else R.string.viewer_sound_on_state,
                    )
                    IconButton(
                        onClick = { controller.toggleMute() },
                        modifier = Modifier.semantics {
                            contentDescription = muteDescription
                            stateDescription = muteState
                        },
                    ) {
                        ViewerSoundIcon(
                            muted = muted,
                            modifier = Modifier.size(24.dp),
                            tint = colors.ink,
                        )
                    }

                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(
                        text = "${ViewerFacts.formatPlaybackTime(displayPositionMs)} / " +
                            ViewerFacts.formatPlaybackTime(durationForUi),
                        style = typography.micro,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )

                    Box {
                        val speedLabel = PlaybackSpeeds.label(controller.speed)
                        val speedDescription = stringResource(
                            R.string.viewer_playback_speed_state,
                            speedLabel,
                        )
                        TextButton(
                            onClick = { speedMenuExpanded = true },
                            modifier = Modifier
                                .heightIn(min = spacing.touchTarget)
                                .semantics {
                                    contentDescription = speedDescription
                                },
                        ) {
                            Text(
                                text = speedLabel,
                                style = typography.label,
                                color = colors.ink,
                            )
                        }
                        DropdownMenu(
                            expanded = speedMenuExpanded,
                            onDismissRequest = { speedMenuExpanded = false },
                        ) {
                            for (speed in PlaybackSpeeds.ALL) {
                                val label = PlaybackSpeeds.label(speed)
                                DropdownMenuItem(
                                    modifier = Modifier.semantics {
                                        selected = speed == controller.speed
                                    },
                                    text = {
                                        Text(
                                            text = label,
                                            style = typography.body,
                                            color = colors.ink,
                                        )
                                    },
                                    leadingIcon = if (speed == controller.speed) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = colors.ink,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        speedMenuExpanded = false
                                        controller.setPlaybackSpeed(speed)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val POSITION_POLL_MS: Long = 250L
