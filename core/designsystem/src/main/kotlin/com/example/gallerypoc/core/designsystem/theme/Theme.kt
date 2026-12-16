package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalGalleryColors = staticCompositionLocalOf { GalleryLightColors }
val LocalGalleryTypography = staticCompositionLocalOf { fallbackGalleryTypography() }
val LocalGallerySpacing = staticCompositionLocalOf { GallerySpacingDefaults }
val LocalGalleryShapes = staticCompositionLocalOf { GalleryShapesDefaults }
val LocalGalleryMotion = staticCompositionLocalOf { GalleryMotionDefaults }
val LocalReduceTransparency = staticCompositionLocalOf { false }

object GalleryTheme {
    val colors: GalleryColors
        @Composable @ReadOnlyComposable get() = LocalGalleryColors.current

    val typography: GalleryTypography
        @Composable @ReadOnlyComposable get() = LocalGalleryTypography.current

    val spacing: GallerySpacing
        @Composable @ReadOnlyComposable get() = LocalGallerySpacing.current

    val shapes: GalleryShapes
        @Composable @ReadOnlyComposable get() = LocalGalleryShapes.current

    val motion: GalleryMotion
        @Composable @ReadOnlyComposable get() = LocalGalleryMotion.current

    val reduceTransparency: Boolean
        @Composable @ReadOnlyComposable get() = LocalReduceTransparency.current
}

/**
 * GalleryVault theme. Light and dark follow the system appearance; there is no in-app switch and
 * no dynamic color. Typography loads Nippo from assets when present and always falls back to the
 * system sans-serif.
 */
@Composable
fun GalleryVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reduceTransparency: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) GalleryDarkColors else GalleryLightColors
    val typography = rememberGalleryTypography()
    val spacing = GallerySpacingDefaults
    val shapes = GalleryShapesDefaults
    val motion = GalleryMotionDefaults
    val colorScheme = remember(colors, darkTheme) { galleryColorScheme(colors, darkTheme) }
    val materialTypography = remember(typography) { typography.toMaterialTypography() }
    val materialShapes = remember(shapes) { shapes.toMaterialShapes() }

    CompositionLocalProvider(
        LocalGalleryColors provides colors,
        LocalGalleryTypography provides typography,
        LocalGallerySpacing provides spacing,
        LocalGalleryShapes provides shapes,
        LocalGalleryMotion provides motion,
        LocalReduceTransparency provides reduceTransparency,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = materialTypography,
            shapes = materialShapes,
            content = content,
        )
    }
}

internal fun galleryColorScheme(
    colors: GalleryColors,
    darkTheme: Boolean,
): ColorScheme {
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        primaryContainer = colors.accent,
        onPrimaryContainer = colors.onAccent,
        inversePrimary = colors.accent,
        secondary = colors.accent,
        onSecondary = colors.onAccent,
        secondaryContainer = colors.surface,
        onSecondaryContainer = colors.ink,
        tertiary = colors.accent,
        onTertiary = colors.onAccent,
        tertiaryContainer = colors.surface,
        onTertiaryContainer = colors.ink,
        background = colors.canvas,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.surface,
        onSurfaceVariant = colors.inkMuted,
        surfaceTint = colors.surface,
        inverseSurface = colors.ink,
        inverseOnSurface = colors.canvas,
        error = colors.danger,
        onError = colors.canvas,
        errorContainer = colors.danger,
        onErrorContainer = colors.canvas,
        outline = colors.inkMuted,
        outlineVariant = colors.inkMuted.copy(alpha = 0.4f),
        scrim = Color.Black,
        surfaceBright = colors.surface,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.surface,
        surfaceContainerHighest = colors.surface,
        surfaceContainerLow = colors.surface,
        surfaceContainerLowest = colors.canvas,
        surfaceDim = colors.surface,
        primaryFixed = colors.accent,
        primaryFixedDim = colors.accent,
        onPrimaryFixed = colors.onAccent,
        onPrimaryFixedVariant = colors.onAccent,
        secondaryFixed = colors.surface,
        secondaryFixedDim = colors.surface,
        onSecondaryFixed = colors.ink,
        onSecondaryFixedVariant = colors.ink,
        tertiaryFixed = colors.surface,
        tertiaryFixedDim = colors.surface,
        onTertiaryFixed = colors.ink,
        onTertiaryFixedVariant = colors.ink,
    )
}
