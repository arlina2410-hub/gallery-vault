package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic color tokens from PHASE1_UI §2.
 *
 * Ratios in the spec are computed against [canvas], except [onAccent] which is against
 * [accent]. Use [ink] for text and icons on glass; only ink sits on glass.
 */
@Immutable
data class GalleryColors(
    val canvas: Color,
    val surface: Color,
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val danger: Color,
) {
    /** Canvas tint at 72% for frosted chrome. */
    val glassTint: Color get() = canvas.copy(alpha = GLASS_TINT_ALPHA)

    /** Solid fallback surface at 94% below Android 12, on low-RAM devices or with reduced transparency. */
    val glassSolid: Color get() = surface.copy(alpha = GLASS_SOLID_ALPHA)

    companion object {
        const val GLASS_TINT_ALPHA: Float = 0.72f
        const val GLASS_SOLID_ALPHA: Float = 0.94f
    }
}

val GalleryLightColors: GalleryColors = GalleryColors(
    canvas = Color(0xFFFFFFFF),
    surface = Color(0xFFF2F2F2),
    ink = Color(0xFF141414),
    inkMuted = Color(0xFF595959),
    accent = Color(0xFF9A4D00),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFB3261E),
)

val GalleryDarkColors: GalleryColors = GalleryColors(
    canvas = Color(0xFF000000),
    surface = Color(0xFF1C1C1C),
    ink = Color(0xFFF2F2F2),
    inkMuted = Color(0xFFABABAB),
    accent = Color(0xFFFFB45C),
    onAccent = Color(0xFF1F1000),
    danger = Color(0xFFFF8A80),
)
