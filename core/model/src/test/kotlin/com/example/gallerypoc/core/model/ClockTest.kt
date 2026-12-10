package com.example.gallerypoc.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ClockTest {
    @Test
    fun fakeClockReturnsInjectedTime() {
        val clock = Clock { 1_796_806_800_000L }

        assertEquals(1_796_806_800_000L, clock.nowMs())
    }

    @Test
    fun fakeClockMovesOnlyWhenToldTo() {
        val clock = FakeClock(1_000L)

        assertEquals(1_000L, clock.nowMs())

        clock.advanceBy(500L)
        assertEquals(1_500L, clock.nowMs())

        clock.setTo(42L)
        assertEquals(42L, clock.nowMs())
    }

    @Test
    fun fakeClockRejectsBackwardsTime() {
        val clock = FakeClock(1_000L)

        assertThrows(IllegalArgumentException::class.java) { clock.advanceBy(-1L) }
    }
}
