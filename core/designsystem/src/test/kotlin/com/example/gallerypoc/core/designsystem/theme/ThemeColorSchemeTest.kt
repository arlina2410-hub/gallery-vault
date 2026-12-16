package com.example.gallerypoc.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeColorSchemeTest {
    @Test
    fun materialSchemeUsesOnlyGalleryNeutralAndAccentRoles() {
        val themes = listOf(
            "light" to (false to GalleryLightColors),
            "dark" to (true to GalleryDarkColors),
        )
        for ((name, theme) in themes) {
            val (dark, colors) = theme
            val scheme = galleryColorScheme(colors, dark)
            assertEquals("$name background", colors.canvas, scheme.background)
            assertEquals("$name onBackground", colors.ink, scheme.onBackground)
            assertEquals("$name surface", colors.surface, scheme.surface)
            assertEquals("$name onSurface", colors.ink, scheme.onSurface)
            assertEquals("$name surfaceVariant", colors.surface, scheme.surfaceVariant)
            assertEquals("$name onSurfaceVariant", colors.inkMuted, scheme.onSurfaceVariant)
            assertEquals("$name surfaceTint", colors.surface, scheme.surfaceTint)
            assertEquals("$name surfaceContainer", colors.surface, scheme.surfaceContainer)
            assertEquals("$name surfaceContainerLowest", colors.canvas, scheme.surfaceContainerLowest)
            assertEquals("$name primary", colors.accent, scheme.primary)
            assertEquals("$name onPrimary", colors.onAccent, scheme.onPrimary)
            assertEquals("$name primaryContainer", colors.accent, scheme.primaryContainer)
            assertEquals("$name onPrimaryContainer", colors.onAccent, scheme.onPrimaryContainer)
            assertEquals("$name primaryFixed", colors.accent, scheme.primaryFixed)
            assertEquals("$name primaryFixedDim", colors.accent, scheme.primaryFixedDim)
            assertEquals("$name onPrimaryFixed", colors.onAccent, scheme.onPrimaryFixed)
            assertEquals("$name onPrimaryFixedVariant", colors.onAccent, scheme.onPrimaryFixedVariant)
            assertEquals("$name secondary", colors.accent, scheme.secondary)
            assertEquals("$name onSecondary", colors.onAccent, scheme.onSecondary)
            assertEquals("$name secondaryContainer", colors.surface, scheme.secondaryContainer)
            assertEquals("$name onSecondaryContainer", colors.ink, scheme.onSecondaryContainer)
            assertEquals("$name secondaryFixed", colors.surface, scheme.secondaryFixed)
            assertEquals("$name onSecondaryFixed", colors.ink, scheme.onSecondaryFixed)
            assertEquals("$name tertiary", colors.accent, scheme.tertiary)
            assertEquals("$name onTertiary", colors.onAccent, scheme.onTertiary)
            assertEquals("$name tertiaryContainer", colors.surface, scheme.tertiaryContainer)
            assertEquals("$name onTertiaryContainer", colors.ink, scheme.onTertiaryContainer)
            assertEquals("$name tertiaryFixed", colors.surface, scheme.tertiaryFixed)
            assertEquals("$name onTertiaryFixed", colors.ink, scheme.onTertiaryFixed)
            assertEquals("$name error", colors.danger, scheme.error)
            assertEquals("$name onError", colors.canvas, scheme.onError)
            assertEquals("$name errorContainer", colors.danger, scheme.errorContainer)
            assertEquals("$name onErrorContainer", colors.canvas, scheme.onErrorContainer)
            assertEquals("$name outline", colors.inkMuted, scheme.outline)
            assertEquals("$name inverseSurface", colors.ink, scheme.inverseSurface)
            assertEquals("$name inverseOnSurface", colors.canvas, scheme.inverseOnSurface)
        }
    }
}
