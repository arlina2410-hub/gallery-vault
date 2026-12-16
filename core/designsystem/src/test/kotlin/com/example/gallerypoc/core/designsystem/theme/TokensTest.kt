package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class TokensTest {
    @Test
    fun spacingStepsMatchSection2() {
        val spacing = GallerySpacingDefaults
        assertEquals(2.dp, spacing.xxs)
        assertEquals(4.dp, spacing.xs)
        assertEquals(8.dp, spacing.sm)
        assertEquals(12.dp, spacing.md)
        assertEquals(16.dp, spacing.lg)
        assertEquals(24.dp, spacing.xl)
        assertEquals(32.dp, spacing.xxl)
        assertEquals(2.dp, spacing.gridGutter)
        assertEquals(48.dp, spacing.touchTarget)
    }

    @Test
    fun motionSpecsMatchSection2() {
        val motion = GalleryMotionDefaults
        assertEquals(1.0f, motion.press.dampingRatio)
        assertEquals(1500f, motion.press.stiffness)
        assertEquals(1.0f, motion.layout.dampingRatio)
        assertEquals(400f, motion.layout.stiffness)
        assertEquals(0.85f, motion.hero.dampingRatio)
        assertEquals(380f, motion.hero.stiffness)
        assertEquals(150, motion.fade.durationMillis)
    }
}
