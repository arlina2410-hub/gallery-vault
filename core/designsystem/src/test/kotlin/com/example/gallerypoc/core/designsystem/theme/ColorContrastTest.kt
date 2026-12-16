package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ColorContrastTest {
    @Test
    fun everyTextBackgroundPairInTheColorTableMeetsWcagAa() {
        val themes = listOf(
            "light" to GalleryLightColors,
            "dark" to GalleryDarkColors,
        )
        for ((themeName, colors) in themes) {
            val pairs = listOf(
                "ink on canvas" to (colors.ink to colors.canvas),
                "ink on surface" to (colors.ink to colors.surface),
                "inkMuted on canvas" to (colors.inkMuted to colors.canvas),
                "inkMuted on surface" to (colors.inkMuted to colors.surface),
                "accent on canvas" to (colors.accent to colors.canvas),
                "accent on surface" to (colors.accent to colors.surface),
                "onAccent on accent" to (colors.onAccent to colors.accent),
                "danger on canvas" to (colors.danger to colors.canvas),
                "danger on surface" to (colors.danger to colors.surface),
                "onError (canvas) on danger" to (colors.canvas to colors.danger),
            )
            for ((pairName, colorsPair) in pairs) {
                val (foreground, background) = colorsPair
                val ratio = contrastRatio(foreground, background)
                assertTrue(
                    "$themeName $pairName contrast ${format(ratio)} is below 4.5",
                    ratio >= MIN_TEXT_CONTRAST,
                )
            }
        }
    }

    @Test
    fun inkOnGlassMeetsWcagAaOverPureBlackAndPureWhite() {
        val themes = listOf(
            "light" to GalleryLightColors,
            "dark" to GalleryDarkColors,
        )
        val backdrops = listOf(
            "pure black" to Color.Black,
            "pure white" to Color.White,
        )
        for ((themeName, colors) in themes) {
            for ((backdropName, backdrop) in backdrops) {
                val glass = compositeOver(colors.glassTint, backdrop)
                val ratio = contrastRatio(colors.ink, glass)
                assertTrue(
                    "$themeName ink on glass over $backdropName contrast ${format(ratio)} is below 4.5",
                    ratio >= MIN_TEXT_CONTRAST,
                )
            }
        }
    }

    @Test
    fun inkOnSolidGlassFallbackMeetsWcagAaOverPureBlackAndPureWhite() {
        val themes = listOf(
            "light" to GalleryLightColors,
            "dark" to GalleryDarkColors,
        )
        val backdrops = listOf(
            "pure black" to Color.Black,
            "pure white" to Color.White,
        )
        for ((themeName, colors) in themes) {
            for ((backdropName, backdrop) in backdrops) {
                val fallback = compositeOver(colors.glassSolid, backdrop)
                val ratio = contrastRatio(colors.ink, fallback)
                assertTrue(
                    "$themeName ink on solid fallback over $backdropName contrast ${format(ratio)} is below 4.5",
                    ratio >= MIN_TEXT_CONTRAST,
                )
            }
        }
    }

    private fun compositeOver(top: Color, bottom: Color): Color {
        val alpha = top.alpha
        return Color(
            red = top.red * alpha + bottom.red * (1f - alpha),
            green = top.green * alpha + bottom.green * (1f - alpha),
            blue = top.blue * alpha + bottom.blue * (1f - alpha),
            alpha = 1f,
        )
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val first = relativeLuminance(foreground)
        val second = relativeLuminance(background)
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)

    private fun linearize(channel: Float): Double {
        val value = channel.toDouble()
        return if (value <= 0.04045) {
            value / 12.92
        } else {
            ((value + 0.055) / 1.055).pow(2.4)
        }
    }

    private fun format(value: Double): String = "%.2f:1".format(value)

    private companion object {
        const val MIN_TEXT_CONTRAST = 4.5
    }
}
