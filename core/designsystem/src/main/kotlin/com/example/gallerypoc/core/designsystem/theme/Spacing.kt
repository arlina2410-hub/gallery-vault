package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spacing steps from PHASE1_UI §2, plus the grid gutter and minimum touch target. */
@Immutable
data class GallerySpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val gridGutter: Dp = 2.dp,
    val touchTarget: Dp = 48.dp,
)

val GallerySpacingDefaults: GallerySpacing = GallerySpacing()
