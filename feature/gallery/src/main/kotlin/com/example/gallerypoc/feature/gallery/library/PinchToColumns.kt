package com.example.gallerypoc.feature.gallery.library

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import com.example.gallerypoc.feature.gallery.gestures.PinchStepTracker
import kotlin.math.abs

/** The media row under the pinch centroid, with the vertical offset inside that row. */
internal data class PinchAnchor(
    val rowIndex: Int,
    val withinItemPx: Float,
    val centroidYPx: Float,
)

internal data class PinchResult(
    val columns: Int,
    val anchor: PinchAnchor,
)

/**
 * Two-finger pinch that steps between 3, 4, 5 and 7 columns without stealing one-finger scroll.
 *
 * The event is consumed only while two or more pointers are down. Each threshold crossing emits
 * the media row under the centroid so the screen can scroll that row back under the fingers after
 * the grid reflows. The tracker survives the reflow so one continuous gesture can cross several
 * steps; [columns] is read at gesture start so external changes (overflow menu) are picked up.
 */
internal fun Modifier.pinchToColumns(
    columns: () -> Int,
    gridState: LazyGridState,
    staticItemCount: Int,
    onStep: (PinchResult) -> Unit,
): Modifier = pointerInput(gridState, staticItemCount) {
    val tracker = PinchStepTracker(columns())
    awaitEachGesture {
        tracker.updateColumns(columns())
        awaitFirstDown(requireUnconsumed = false)
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.count { it.pressed }
            if (pressed == 0) break
            if (pressed >= 2) {
                val zoom = event.calculateZoom()
                if (zoom.isFinite() && zoom != 1f) {
                    event.changes.forEach { change ->
                        if (change.pressed) change.consume()
                    }
                    val step = tracker.onZoom(zoom)
                    if (step != null) {
                        val centroid = event.calculateCentroid(useCurrent = true)
                        onStep(
                            PinchResult(
                                columns = step.columns,
                                anchor = gridState.anchorAt(centroid, staticItemCount),
                            ),
                        )
                    }
                }
            }
        }
        tracker.onGestureEnd()
    }
}

private fun LazyGridState.anchorAt(centroid: Offset, staticItemCount: Int): PinchAnchor {
    val visible = layoutInfo.visibleItemsInfo
    val item = visible.firstOrNull { info ->
        centroid.y >= info.offset.y && centroid.y <= info.offset.y + info.size.height
    } ?: visible.minByOrNull { info ->
        abs(centroid.y - (info.offset.y + info.size.height / 2f))
    }
    val rowIndex = ((item?.index ?: firstVisibleItemIndex) - staticItemCount).coerceAtLeast(0)
    val withinItem = if (item != null) {
        (centroid.y - item.offset.y).coerceIn(0f, item.size.height.toFloat())
    } else {
        0f
    }
    return PinchAnchor(
        rowIndex = rowIndex,
        withinItemPx = withinItem,
        centroidYPx = centroid.y,
    )
}
