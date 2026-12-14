package com.example.gallerypoc.core.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JpegSizeFitterTest {
    @Test
    fun `drops quality until the byte budget fits`() {
        val attempted = mutableListOf<Int>()
        val fitter = JpegSizeFitter(maxBytes = 200_000)

        val bytes = fitter.firstWithinBudget { quality ->
            attempted += quality
            ByteArray(quality * 3_000)
        }

        assertEquals(listOf(90, 80, 70, 60), attempted)
        assertEquals(180_000, bytes?.size)
    }

    @Test
    fun `accepts a frame exactly at the budget`() {
        val fitter = JpegSizeFitter(maxBytes = 100)

        val bytes = fitter.firstWithinBudget { ByteArray(100) }

        assertEquals(100, bytes?.size)
    }

    @Test
    fun `returns null when even the lowest quality is too large`() {
        val fitter = JpegSizeFitter(maxBytes = 10)

        assertNull(fitter.firstWithinBudget { ByteArray(11) })
    }

    @Test
    fun `does not alter the chosen bytes`() {
        val fitter = JpegSizeFitter(maxBytes = 1_000)
        val payload = byteArrayOf(1, 2, 3)

        val bytes = fitter.firstWithinBudget { payload }

        assertArrayEquals(payload, bytes)
    }
}
