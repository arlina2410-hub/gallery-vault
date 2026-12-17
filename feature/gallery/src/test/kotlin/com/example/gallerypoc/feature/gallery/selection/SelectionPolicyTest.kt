package com.example.gallerypoc.feature.gallery.selection

import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionPolicyTest {
    @Test
    fun chunksFiveHundredItemsIntoTenBoundedDeleteChunks() {
        val items = (1..501).toList()
        val chunks = SelectionPolicy.chunks(items)
        assertEquals(6, chunks.size)
        assertTrue(chunks.all { it.size <= SelectionPolicy.DELETE_CHUNK_SIZE })
        assertEquals(listOf(100, 100, 100, 100, 100, 1), chunks.map { it.size })
        assertEquals(items, chunks.flatten())

        val exactly500 = SelectionPolicy.chunks((1..500).toList())
        assertEquals(5, exactly500.size)
        assertTrue(exactly500.all { it.size == 100 })
    }

    @Test
    fun sharePlanCapsLargeSelectionsAndReportsOmittedCount() {
        val plan = SelectionPolicy.sharePlan((1..512).toList())
        assertEquals(SelectionPolicy.MAX_SHARE_ITEMS, plan.shared.size)
        assertEquals(412, plan.omittedCount)
        assertEquals(512, plan.totalCount)
        assertTrue(plan.wasCapped)

        val atCap = SelectionPolicy.sharePlan((1..100).toList())
        assertEquals(100, atCap.shared.size)
        assertEquals(0, atCap.omittedCount)
        assertFalse(atCap.wasCapped)

        val empty = SelectionPolicy.sharePlan(emptyList<Int>())
        assertEquals(0, empty.totalCount)
        assertFalse(empty.wasCapped)
    }

    @Test
    fun rangeResolvesAcrossUnloadedPagesInBothDirections() {
        val keys = (0 until 750).map { MediaKey("external_primary", it.toLong()) }
        val anchor = keys[512]
        val target = keys[7]
        val forward = SelectionPolicy.resolveRange(keys, anchor, target)
        val backward = SelectionPolicy.resolveRange(keys, target, anchor)
        assertEquals(506, forward?.size)
        assertEquals(forward, backward)
        assertTrue(anchor in forward.orEmpty())
        assertTrue(target in forward.orEmpty())

        val same = SelectionPolicy.resolveRange(keys, anchor, anchor)
        assertEquals(setOf(anchor), same)
    }

    @Test
    fun rangeReturnsNullWhenEndpointCannotBeResolved() {
        val keys = (0 until 20).map { MediaKey("external_primary", it.toLong()) }
        val missing = MediaKey("external_primary", 999L)
        assertNull(SelectionPolicy.resolveRange(keys, keys[2], missing))
        assertEquals(setOf(keys[2], missing), SelectionPolicy.resolveRangeOrEndpoints(keys, keys[2], missing))
        assertEquals(
            setOf(keys[2], keys[3], keys[4]),
            SelectionPolicy.resolveRangeOrEndpoints(keys, keys[2], keys[4]),
        )
    }

    @Test
    fun edgeVelocityIsZeroInsideContentAndClampedAtEdges() {
        assertEquals(
            0f,
            SelectionScroll.edgeVelocity(
                pointerY = 500f,
                topEdgePx = 100f,
                bottomEdgePx = 900f,
                edgeZonePx = 72f,
                maxSpeedPx = 40f,
            ),
            0.001f,
        )
        assertEquals(
            -40f,
            SelectionScroll.edgeVelocity(
                pointerY = 10f,
                topEdgePx = 100f,
                bottomEdgePx = 900f,
                edgeZonePx = 72f,
                maxSpeedPx = 40f,
            ),
            0.001f,
        )
        assertEquals(
            40f,
            SelectionScroll.edgeVelocity(
                pointerY = 1200f,
                topEdgePx = 100f,
                bottomEdgePx = 900f,
                edgeZonePx = 72f,
                maxSpeedPx = 40f,
            ),
            0.001f,
        )
        assertEquals(
            0f,
            SelectionScroll.edgeVelocity(10f, 100f, 900f, 0f, 40f),
            0.001f,
        )
    }
}
