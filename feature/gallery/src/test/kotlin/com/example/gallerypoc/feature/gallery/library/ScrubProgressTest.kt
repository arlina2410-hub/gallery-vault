package com.example.gallerypoc.feature.gallery.library

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrubProgressTest {
    @Test
    fun scrubProgressCoversTrackEndsWithThumbRadiusOffset() {
        assertEquals(0f, scrubProgressForY(y = 0f, heightPx = 504f, thumbHeightPx = 56f), 0.0001f)
        assertEquals(0f, scrubProgressForY(y = 28f, heightPx = 504f, thumbHeightPx = 56f), 0.0001f)
        assertEquals(0.5f, scrubProgressForY(y = 252f, heightPx = 504f, thumbHeightPx = 56f), 0.0001f)
        assertEquals(1f, scrubProgressForY(y = 476f, heightPx = 504f, thumbHeightPx = 56f), 0.0001f)
        assertEquals(1f, scrubProgressForY(y = 600f, heightPx = 504f, thumbHeightPx = 56f), 0.0001f)
    }

    @Test
    fun scrubProgressClampsAboveAndBelowTrack() {
        assertEquals(0f, scrubProgressForY(y = -40f, heightPx = 504f, thumbHeightPx = 56f), 0.0001f)
        assertEquals(1f, scrubProgressForY(y = 10_000f, heightPx = 504f, thumbHeightPx = 56f), 0.0001f)
    }

    @Test
    fun scrubProgressHandlesTinyOrDegenerateTrack() {
        assertEquals(0f, scrubProgressForY(y = 10f, heightPx = 56f, thumbHeightPx = 56f), 0.0001f)
        assertEquals(0f, scrubProgressForY(y = 10f, heightPx = 20f, thumbHeightPx = 56f), 0.0001f)
    }
}
