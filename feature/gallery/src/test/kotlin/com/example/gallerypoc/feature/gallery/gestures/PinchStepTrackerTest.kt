package com.example.gallerypoc.feature.gallery.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinchStepTrackerTest {
    @Test
    fun spreadingFingersStepsTowardFewerColumns() {
        val tracker = PinchStepTracker(4)

        assertEquals(PinchStep(3), tracker.onZoom(1.30f))
        assertEquals(3, tracker.columns)
        assertNull(tracker.onZoom(1.30f))
        assertEquals(3, tracker.columns)
    }

    @Test
    fun pinchingTogetherStepsTowardMoreColumnsThroughFiveToSeven() {
        val tracker = PinchStepTracker(3)

        assertEquals(PinchStep(4), tracker.onZoom(0.75f))
        assertEquals(PinchStep(5), tracker.onZoom(0.70f))
        assertEquals(PinchStep(7), tracker.onZoom(0.70f))
        assertNull(tracker.onZoom(0.70f))
        assertEquals(7, tracker.columns)
    }

    @Test
    fun longGestureCrossesMultipleStepsAsZoomAccumulates() {
        val tracker = PinchStepTracker(4)

        assertNull(tracker.onZoom(0.90f))
        assertNull(tracker.onZoom(0.90f))
        assertEquals(PinchStep(5), tracker.onZoom(0.90f))
        assertEquals(PinchStep(7), tracker.onZoom(0.70f))
    }

    @Test
    fun subThresholdEventsAccumulateBeforeStepping() {
        val tracker = PinchStepTracker(4)

        assertNull(tracker.onZoom(1.10f))
        assertNull(tracker.onZoom(1.10f))
        assertEquals(PinchStep(3), tracker.onZoom(1.10f))
    }

    @Test
    fun invalidZoomValuesAreIgnoredAndDoNotAccumulate() {
        val tracker = PinchStepTracker(4)

        assertNull(tracker.onZoom(0f))
        assertNull(tracker.onZoom(-1f))
        assertNull(tracker.onZoom(Float.NaN))
        assertNull(tracker.onZoom(Float.POSITIVE_INFINITY))
        assertNull(tracker.onZoom(Float.NEGATIVE_INFINITY))
        assertEquals(4, tracker.columns)
        assertEquals(PinchStep(3), tracker.onZoom(1.30f))
    }

    @Test
    fun gestureEndAndColumnUpdateResetAccumulation() {
        val tracker = PinchStepTracker(4)

        assertNull(tracker.onZoom(1.20f))
        tracker.onGestureEnd()
        assertNull(tracker.onZoom(1.10f))

        tracker.updateColumns(6)
        assertEquals(4, tracker.columns)
        assertEquals(PinchStep(5), tracker.onZoom(0.70f))
    }

    @Test
    fun startingColumnsAreNormalized() {
        assertEquals(4, PinchStepTracker(0).columns)
        assertEquals(7, PinchStepTracker(7).columns)
    }
}
