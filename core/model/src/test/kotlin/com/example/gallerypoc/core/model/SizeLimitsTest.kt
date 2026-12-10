package com.example.gallerypoc.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeLimitsTest {
    @Test
    fun limitsMatchPrdSection82() {
        assertEquals(2_097_152_000L, SizeLimits.FREE_MAX_BYTES)
        assertEquals(4_194_304_000L, SizeLimits.PREMIUM_MAX_BYTES)
        assertEquals(SizeLimits.FREE_MAX_BYTES, SizeLimits.maxBytes(isPremium = false))
        assertEquals(SizeLimits.PREMIUM_MAX_BYTES, SizeLimits.maxBytes(isPremium = true))
    }

    @Test
    fun exceedsLimitIsStrictlyAboveTheLimit() {
        assertFalse(SizeLimits.exceedsLimit(SizeLimits.FREE_MAX_BYTES, isPremium = false))
        assertTrue(SizeLimits.exceedsLimit(SizeLimits.FREE_MAX_BYTES + 1, isPremium = false))
        assertFalse(SizeLimits.exceedsLimit(SizeLimits.PREMIUM_MAX_BYTES, isPremium = true))
        assertTrue(SizeLimits.exceedsLimit(SizeLimits.PREMIUM_MAX_BYTES + 1, isPremium = true))
    }

    @Test
    fun isNearLimitStartsAtNinetyPercent() {
        val threshold = SizeLimits.FREE_MAX_BYTES * 90 / 100

        assertTrue(SizeLimits.isNearLimit(threshold, isPremium = false))
        assertFalse(SizeLimits.isNearLimit(threshold - 1, isPremium = false))
        assertFalse(SizeLimits.isNearLimit(SizeLimits.FREE_MAX_BYTES, isPremium = true))
    }
}
