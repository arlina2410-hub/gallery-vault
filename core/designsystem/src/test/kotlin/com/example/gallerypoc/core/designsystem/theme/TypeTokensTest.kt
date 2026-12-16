package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypeTokensTest {
    private val typography = fallbackGalleryTypography()

    @Test
    fun nippoStylesNeverDropBelow17Sp() {
        val nippoStyles = listOf(
            "date" to typography.date,
            "title" to typography.title,
            "section" to typography.section,
        )
        for ((name, style) in nippoStyles) {
            assertTrue(
                "$name is ${style.fontSize} below the 17 sp Nippo floor",
                style.fontSize >= 17.sp,
            )
        }
    }

    @Test
    fun typeScaleMatchesSection2() {
        assertEquals(32.sp, typography.date.fontSize)
        assertEquals(36.sp, typography.date.lineHeight)
        assertEquals(22.sp, typography.title.fontSize)
        assertEquals(28.sp, typography.title.lineHeight)
        assertEquals(17.sp, typography.section.fontSize)
        assertEquals(22.sp, typography.section.lineHeight)
        assertEquals(16.sp, typography.body.fontSize)
        assertEquals(24.sp, typography.body.lineHeight)
        assertEquals(14.sp, typography.label.fontSize)
        assertEquals(20.sp, typography.label.lineHeight)
        assertEquals(12.sp, typography.meta.fontSize)
        assertEquals(16.sp, typography.meta.lineHeight)
        assertEquals(11.sp, typography.micro.fontSize)
        assertEquals(14.sp, typography.micro.lineHeight)
    }

    @Test
    fun microUsesTabularFigures() {
        assertEquals("tnum", typography.micro.fontFeatureSettings)
    }
}
