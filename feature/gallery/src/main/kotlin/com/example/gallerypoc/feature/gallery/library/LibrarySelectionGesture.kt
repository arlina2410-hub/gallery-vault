package com.example.gallerypoc.feature.gallery.library

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import com.example.gallerypoc.feature.gallery.selection.SelectionScroll
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayout
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutEntry

/** Live state for the long-press drag selection gesture and its edge auto-scroll loop. */
internal class DragSelectionState {
    val active: MutableState<Boolean> = mutableStateOf(false)
    val pointer: MutableState<Offset?> = mutableStateOf(null)
    val velocity: MutableState<Float> = mutableStateOf(0f)
    val lastKey: MutableState<MediaKey?> = mutableStateOf(null)
}

/** Resolves the media row under a grid-local pointer position, including placeholder rows. */
internal fun mediaKeyAt(
    pointer: Offset,
    layoutInfo: LazyGridLayoutInfo,
    layout: TimelineLayout?,
): MediaKey? {
    val targetLayout = layout ?: return null
    for (item in layoutInfo.visibleItemsInfo) {
        val left = item.offset.x
        val top = item.offset.y
        if (pointer.x < left || pointer.x >= left + item.size.width) continue
        if (pointer.y < top || pointer.y >= top + item.size.height) continue
        val pagingIndex = item.index - LIBRARY_STATIC_ITEM_COUNT
        val entry = targetLayout.entryAt(pagingIndex)
        return (entry as? TimelineLayoutEntry.Media)?.key
    }
    return null
}

internal fun selectionEdgeVelocity(
    pointerY: Float,
    viewportHeight: Int,
    headerHeightPx: Int,
    bottomBarHeightPx: Int,
    edgeZonePx: Float,
    maxSpeedPx: Float,
): Float = SelectionScroll.edgeVelocity(
    pointerY = pointerY,
    topEdgePx = headerHeightPx.toFloat(),
    bottomEdgePx = viewportHeight.toFloat() - bottomBarHeightPx.toFloat(),
    edgeZonePx = edgeZonePx,
    maxSpeedPx = maxSpeedPx,
)

internal fun Modifier.timelineSelectionDrag(
    gridState: LazyGridState,
    layout: () -> TimelineLayout?,
    headerHeightPx: () -> Int,
    bottomBarHeightPx: () -> Int,
    edgeZonePx: Float,
    maxSpeedPx: Float,
    drag: DragSelectionState,
    onStart: (MediaKey) -> Unit,
    onExtend: (MediaKey) -> Unit,
): Modifier = pointerInput(Unit) {
    fun updatePointer(pointer: Offset) {
        drag.pointer.value = pointer
        drag.velocity.value = selectionEdgeVelocity(
            pointerY = pointer.y,
            viewportHeight = gridState.layoutInfo.viewportSize.height,
            headerHeightPx = headerHeightPx(),
            bottomBarHeightPx = bottomBarHeightPx(),
            edgeZonePx = edgeZonePx,
            maxSpeedPx = maxSpeedPx,
        )
        val key = mediaKeyAt(pointer, gridState.layoutInfo, layout())
        if (key != null && key != drag.lastKey.value) {
            drag.lastKey.value = key
            onExtend(key)
        }
    }

    detectDragGesturesAfterLongPress(
        onDragStart = { offset ->
            val key = mediaKeyAt(offset, gridState.layoutInfo, layout())
            if (key != null) {
                drag.active.value = true
                drag.lastKey.value = key
                onStart(key)
                updatePointer(offset)
            }
        },
        onDrag = { change, dragAmount ->
            change.consume()
            val current = drag.pointer.value
            if (current != null) updatePointer(current + dragAmount)
        },
        onDragEnd = {
            drag.active.value = false
            drag.pointer.value = null
            drag.velocity.value = 0f
            drag.lastKey.value = null
        },
        onDragCancel = {
            drag.active.value = false
            drag.pointer.value = null
            drag.velocity.value = 0f
            drag.lastKey.value = null
        },
    )
}

/** Scrolls while the pointer rests in the top/bottom edge zone and extends to the new tile. */
internal suspend fun autoScrollSelection(
    gridState: LazyGridState,
    drag: DragSelectionState,
    layout: () -> TimelineLayout?,
    onExtend: (MediaKey) -> Unit,
) {
    while (drag.active.value) {
        val speed = drag.velocity.value
        if (speed != 0f) {
            gridState.scrollBy(speed)
            val pointer = drag.pointer.value
            val key = pointer?.let { mediaKeyAt(it, gridState.layoutInfo, layout()) }
            if (key != null && key != drag.lastKey.value) {
                drag.lastKey.value = key
                onExtend(key)
            }
        }
        androidx.compose.runtime.withFrameNanos { }
    }
}
