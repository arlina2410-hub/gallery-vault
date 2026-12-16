package com.example.gallerypoc.core.designsystem.theme

import android.content.res.AssetManager
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Type tokens from PHASE1_UI §2.
 *
 * Nippo is used only for [date], [title] and [section], never below 17 sp. Inter carries body,
 * label, meta and micro. Both families fall back to the system sans-serif when their asset files
 * are absent, so the module compiles and renders without downloaded fonts.
 */
@Immutable
data class GalleryTypography(
    val date: TextStyle,
    val title: TextStyle,
    val section: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val meta: TextStyle,
    val micro: TextStyle,
)

internal object GalleryFontAssets {
    const val NIPPO_MEDIUM: String = "fonts/nippo_medium.ttf"
    const val INTER_REGULAR: String = "fonts/Inter-Regular.ttf"
    const val INTER_MEDIUM: String = "fonts/Inter-Medium.ttf"
}

@Composable
fun rememberGalleryTypography(): GalleryTypography {
    val assets = LocalContext.current.assets
    return remember(assets) { createGalleryTypography(assets) }
}

fun createGalleryTypography(assets: AssetManager): GalleryTypography {
    val display = loadFontFamily(
        assets = assets,
        files = listOf(GalleryFontAssets.NIPPO_MEDIUM to FontWeight.Medium),
        fallback = FontFamily.SansSerif,
    )
    val body = loadFontFamily(
        assets = assets,
        files = listOf(
            GalleryFontAssets.INTER_REGULAR to FontWeight.Normal,
            GalleryFontAssets.INTER_MEDIUM to FontWeight.Medium,
        ),
        fallback = FontFamily.SansSerif,
    )
    return galleryTypography(display = display, body = body)
}

internal fun fallbackGalleryTypography(): GalleryTypography =
    galleryTypography(display = FontFamily.SansSerif, body = FontFamily.SansSerif)

internal fun galleryTypography(
    display: FontFamily,
    body: FontFamily,
): GalleryTypography = GalleryTypography(
    date = TextStyle(
        fontFamily = display,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 36.sp,
    ),
    title = TextStyle(
        fontFamily = display,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    section = TextStyle(
        fontFamily = display,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    ),
    body = TextStyle(
        fontFamily = body,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    label = TextStyle(
        fontFamily = body,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    meta = TextStyle(
        fontFamily = body,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    micro = TextStyle(
        fontFamily = body,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
)

private fun loadFontFamily(
    assets: AssetManager,
    files: List<Pair<String, FontWeight>>,
    fallback: FontFamily,
): FontFamily {
    val loaded = files.mapNotNull { (path, weight) ->
        runCatching {
            // Probe first so a missing asset is a clean fallback instead of a render-time failure.
            assets.open(path).close()
            Font(
                path = path,
                assetManager = assets,
                weight = weight,
                style = FontStyle.Normal,
            )
        }.getOrNull()
    }
    return if (loaded.isEmpty()) fallback else FontFamily(loaded)
}

internal fun GalleryTypography.toMaterialTypography(): Typography = Typography(
    displayLarge = date,
    displayMedium = date,
    displaySmall = title,
    headlineLarge = title,
    headlineMedium = title,
    headlineSmall = section,
    titleLarge = section,
    titleMedium = label,
    titleSmall = label,
    bodyLarge = body,
    bodyMedium = body,
    bodySmall = meta,
    labelLarge = label,
    labelMedium = label,
    labelSmall = micro,
)
