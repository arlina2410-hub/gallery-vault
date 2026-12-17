package com.example.gallerypoc.feature.gallery.gestures

import com.example.gallerypoc.feature.gallery.timeline.ColumnCounts

/** Result of crossing a pinch threshold: the new column count. */
data class PinchStep(val columns: Int)

/**
 * Converts continuous pinch zoom into discrete column steps (3, 4, 5, 7).
 *
 * Spreading fingers (zoom > 1) enlarges tiles, so it moves toward fewer columns. Pinching
 * together (zoom < 1) moves toward more columns. The accumulator resets after each step so one
 * long gesture can cross several steps.
 */
class PinchStepTracker(initialColumns: Int) {
    var columns: Int = ColumnCounts.normalize(initialColumns)
        private set

    private var accumulatedZoom: Float = 1f

    fun updateColumns(columns: Int) {
        this.columns = ColumnCounts.normalize(columns)
        accumulatedZoom = 1f
    }

    fun onZoom(eventZoom: Float): PinchStep? {
        if (!eventZoom.isFinite() || eventZoom <= 0f) return null
        accumulatedZoom *= eventZoom
        val index = ColumnCounts.ALLOWED.indexOf(columns)
        return when {
            accumulatedZoom >= ZOOM_IN_THRESHOLD -> {
                accumulatedZoom = 1f
                if (index > 0) {
                    columns = ColumnCounts.ALLOWED[index - 1]
                    PinchStep(columns)
                } else {
                    null
                }
            }

            accumulatedZoom <= ZOOM_OUT_THRESHOLD -> {
                accumulatedZoom = 1f
                if (index < ColumnCounts.ALLOWED.lastIndex) {
                    columns = ColumnCounts.ALLOWED[index + 1]
                    PinchStep(columns)
                } else {
                    null
                }
            }

            else -> null
        }
    }

    fun onGestureEnd() {
        accumulatedZoom = 1f
    }

    companion object {
        const val ZOOM_IN_THRESHOLD: Float = 1.25f
        const val ZOOM_OUT_THRESHOLD: Float = 0.8f
    }
}
