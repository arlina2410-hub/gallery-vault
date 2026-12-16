package com.example.gallerypoc.core.designsystem.glass

import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.designsystem.theme.GalleryColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassFallbackTest {
    @Test
    fun blurRunsOnlyOnAndroid12OrNewer() {
        assertFalse(
            shouldUseBlur(hazeAvailable = true, sdkInt = 30, isLowRam = false, reduceTransparency = false),
        )
        assertTrue(
            shouldUseBlur(hazeAvailable = true, sdkInt = 31, isLowRam = false, reduceTransparency = false),
        )
    }

    @Test
    fun solidFallbackOnLowRamOrReduceTransparencyOrMissingHazeSource() {
        assertFalse(
            shouldUseBlur(hazeAvailable = true, sdkInt = 36, isLowRam = true, reduceTransparency = false),
        )
        assertFalse(
            shouldUseBlur(hazeAvailable = true, sdkInt = 36, isLowRam = false, reduceTransparency = true),
        )
        assertFalse(
            shouldUseBlur(hazeAvailable = false, sdkInt = 36, isLowRam = false, reduceTransparency = false),
        )
    }

    @Test
    fun glassTokensMatchSection2() {
        assertEquals(24.dp, GlassDefaults.blurRadius)
        assertEquals(2, GlassDefaults.maxSurfacesOnScreen)
        assertEquals(0.72f, GalleryColors.GLASS_TINT_ALPHA)
        assertEquals(0.94f, GalleryColors.GLASS_SOLID_ALPHA)
    }
}
