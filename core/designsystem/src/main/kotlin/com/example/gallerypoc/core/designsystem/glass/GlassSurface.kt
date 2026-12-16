package com.example.gallerypoc.core.designsystem.glass

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.designsystem.theme.LocalReduceTransparency
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

object GlassDefaults {
    val blurRadius: Dp = 24.dp
    const val maxSurfacesOnScreen: Int = 2
}

/**
 * The single frosted-glass surface from PHASE1_UI §2.
 *
 * Apply [Modifier.hazeSource] to the scrolling content behind this surface and pass the same
 * [hazeState]. The surface blurs with a 24 dp radius and a 72% canvas tint on Android 12+.
 * Below Android 12, on low-RAM devices, when [hazeState] is null, or when Reduce transparency is
 * on, it falls back to the 94% solid surface with no blur.
 *
 * Usage rules: only floating chrome (header, bottom bar, selection bar), never tiles, sheets or
 * video, and at most two surfaces at once. Only ink text and icons sit on top of glass; this
 * composable provides ink as `LocalContentColor` so descendants default to it.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    shape: Shape = GalleryTheme.shapes.floatingBar,
    tint: Color = GalleryTheme.colors.glassTint,
    fallbackColor: Color = GalleryTheme.colors.glassSolid,
    blurRadius: Dp = GlassDefaults.blurRadius,
    contentPadding: PaddingValues = PaddingValues(),
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val reduceTransparency = LocalReduceTransparency.current
    val lowRam = remember(context) { context.isLowRamDevice() }
    val canBlur = shouldUseBlur(
        hazeAvailable = hazeState != null,
        sdkInt = Build.VERSION.SDK_INT,
        isLowRam = lowRam,
        reduceTransparency = reduceTransparency,
    )

    val surfaceModifier = if (canBlur) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = Color.Transparent,
                tints = listOf(HazeTint(tint)),
                blurRadius = blurRadius,
                noiseFactor = 0f,
                fallbackTint = HazeTint(fallbackColor),
            ),
        ) {
            blurEnabled = true
        }
    } else {
        Modifier.background(fallbackColor)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .then(surfaceModifier),
        contentAlignment = contentAlignment,
    ) {
        CompositionLocalProvider(LocalContentColor provides GalleryTheme.colors.ink) {
            Box(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    }
}

/** Blur is allowed only on Android 12+ with a haze source, not on low-RAM and not with Reduce transparency. */
internal fun shouldUseBlur(
    hazeAvailable: Boolean,
    sdkInt: Int,
    isLowRam: Boolean,
    reduceTransparency: Boolean,
): Boolean = hazeAvailable &&
    sdkInt >= Build.VERSION_CODES.S &&
    !isLowRam &&
    !reduceTransparency

private fun Context.isLowRamDevice(): Boolean {
    val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    return activityManager?.isLowRamDevice == true
}
