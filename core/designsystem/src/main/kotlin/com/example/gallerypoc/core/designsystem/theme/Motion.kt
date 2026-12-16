package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable

/**
 * Motion tokens from PHASE1_UI §2.
 *
 * Compose animations honour the system animator duration scale. When that scale is 0, movement
 * snaps or uses [fade] instead; [hero] is the only spec that overshoots.
 */
@Immutable
data class GalleryMotion(
    val press: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 1500f),
    val layout: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 400f),
    val hero: SpringSpec<Float> = spring(dampingRatio = 0.85f, stiffness = 380f),
    val fade: TweenSpec<Float> = tween(durationMillis = 150),
)

val GalleryMotionDefaults: GalleryMotion = GalleryMotion()
