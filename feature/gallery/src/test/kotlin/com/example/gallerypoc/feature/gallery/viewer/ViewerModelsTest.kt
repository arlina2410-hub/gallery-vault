package com.example.gallerypoc.feature.gallery.viewer

import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class ViewerModelsTest {
    private val launch = ViewerLaunch(
        key = MediaKey("external_primary", 42L),
        filter = TimelineFilter.FAVORITES,
        hiddenBucketIds = setOf("bucket:b", "bucket:a"),
        layoutMode = TimelineLayoutMode.MONTH,
        today = LocalDate.of(2026, 12, 17),
    )

    @Test
    fun launchSaveableRoundTripPreservesQueryAndCurrentKey() {
        val values = launch.toSaveableList()
        assertEquals(launch, ViewerLaunch.fromSaveableList(values))
    }

    @Test
    fun launchRoundTripHandlesNoHiddenBuckets() {
        val clean = launch.copy(hiddenBucketIds = emptySet(), filter = TimelineFilter.ALL)
        val values = clean.toSaveableList()
        assertEquals(clean, ViewerLaunch.fromSaveableList(values))
        assertEquals(clean, ViewerLaunch.fromSaveableList(values.toTypedArray().toList()))
    }

    @Test
    fun launchRestoreRejectsMalformedState() {
        assertNull(ViewerLaunch.fromSaveableList(emptyList<String>()))
        assertNull(ViewerLaunch.fromSaveableList(listOf("v", "id", "ALL", "DAY", "0", "0")))
        assertNull(
            ViewerLaunch.fromSaveableList(
                listOf("external_primary", "not-a-long", "ALL", "DAY", "0", "0"),
            ),
        )
        assertNull(
            ViewerLaunch.fromSaveableList(
                listOf("external_primary", "1", "ALL", "UNKNOWN", "0", "0"),
            ),
        )
        assertNull(
            ViewerLaunch.fromSaveableList(
                listOf("external_primary", "1", "ALL", "DAY", "not-a-date", "0"),
            ),
        )
        assertNull(
            ViewerLaunch.fromSaveableList(
                listOf("external_primary", "1", "ALL", "DAY", "0", "2", "one"),
            ),
        )
        assertNull(
            ViewerLaunch.fromSaveableList(
                listOf("", "1", "ALL", "DAY", "0", "0"),
            ),
        )
    }

    @Test
    fun launchRestoreDefaultsUnknownFilterToAllAndTrimsNothingElse() {
        val restored = ViewerLaunch.fromSaveableList(
            listOf("external_primary", "7", "BOGUS", "DAY", "0", "1", "bucket"),
        )
        assertEquals(TimelineFilter.ALL, restored?.filter)
        assertEquals(setOf("bucket"), restored?.hiddenBucketIds)
        assertEquals(MediaKey("external_primary", 7L), restored?.key)
    }

    @Test
    fun sharedKeyUsesStableMediaId() {
        val key = MediaKey("external_primary", 9L)
        assertEquals("media:${key.stableId}", key.viewerSharedKey())
        assertEquals("media:media:external_primary:9", key.viewerSharedKey())
        assertTrue(key.viewerSharedKey() != MediaKey("external_primary", 10L).viewerSharedKey())
    }

    @Test
    fun playbackSpeedsAreTheFourRequiredChoices() {
        assertEquals(listOf(0.5f, 1f, 1.5f, 2f), PlaybackSpeeds.ALL)
        assertEquals("0.5\u00d7", PlaybackSpeeds.label(0.5f))
        assertEquals("1\u00d7", PlaybackSpeeds.label(1f))
        assertEquals("1.5\u00d7", PlaybackSpeeds.label(1.5f))
        assertEquals("2\u00d7", PlaybackSpeeds.label(2f))
    }

    @Test
    fun deletePolicyUsesSystemRequestFromApi30() {
        assertFalse(ViewerDeletePolicy.usesSystemDeleteRequest(29))
        assertTrue(ViewerDeletePolicy.usesSystemDeleteRequest(30))
        assertTrue(ViewerDeletePolicy.usesSystemDeleteRequest(36))
        assertTrue(ViewerDeletePolicy.needsInAppConfirmation(29))
        assertFalse(ViewerDeletePolicy.needsInAppConfirmation(30))
    }

    @Test
    fun factsFormatFileMetadata() {
        assertEquals("0 B", ViewerFacts.formatBytes(0L, Locale.US))
        assertEquals("1023 B", ViewerFacts.formatBytes(1023L, Locale.US))
        assertEquals("1.5 KB", ViewerFacts.formatBytes(1536L, Locale.US))
        assertEquals("1.0 MB", ViewerFacts.formatBytes(1_048_576L, Locale.US))
        assertEquals("150 MB", ViewerFacts.formatBytes(150L * 1_048_576L, Locale.US))
        assertEquals("\u2014", ViewerFacts.formatBytes(-1L, Locale.US))
        assertEquals("4000 \u00d7 3000", ViewerFacts.formatResolution(4000, 3000))
        assertNull(ViewerFacts.formatResolution(0, 3000))
        assertEquals("f/2.8", ViewerFacts.formatAperture(2.8))
        assertNull(ViewerFacts.formatAperture(0.0))
        assertEquals("1/125 s", ViewerFacts.formatShutter(0.008))
        assertEquals("2.0 s", ViewerFacts.formatShutter(2.0))
        assertNull(ViewerFacts.formatShutter(null))
        assertEquals("400", ViewerFacts.formatIso(400))
        assertNull(ViewerFacts.formatIso(0))
        assertEquals("DCIM/Camera", ViewerFacts.formatFolder("/DCIM/Camera/"))
        assertNull(ViewerFacts.formatFolder(" / "))
        assertEquals("24 mm", ViewerFacts.formatFocalLength(24.0))
        assertNull(ViewerFacts.formatFocalLength(-1.0))
        assertEquals("51.50735, -0.12776", ViewerFacts.formatCoordinates(51.50735, -0.12776))
    }

    @Test
    fun playbackClockFormatsMinutesHoursAndNegativeInput() {
        assertEquals("0:00", ViewerFacts.formatPlaybackTime(0L))
        assertEquals("0:05", ViewerFacts.formatPlaybackTime(5_999L))
        assertEquals("1:05", ViewerFacts.formatPlaybackTime(65_000L))
        assertEquals("1:02:03", ViewerFacts.formatPlaybackTime(3_723_000L))
        assertEquals("0:00", ViewerFacts.formatPlaybackTime(-500L))
    }

    @Test
    fun pagingAnchorsByKeyAndClampsFallback() {
        val keys = listOf(
            MediaKey("external_primary", 3L),
            MediaKey("external_primary", 2L),
            MediaKey("external_primary", 1L),
        )
        assertEquals(1, ViewerPaging.indexOfKey(keys, MediaKey("external_primary", 2L)))
        assertEquals(-1, ViewerPaging.indexOfKey(keys, MediaKey("external_primary", 99L)))
        assertEquals(-1, ViewerPaging.indexOfKey(keys, null))
        assertNull(ViewerPaging.fallbackIndex(0, 0))
        assertEquals(0, ViewerPaging.fallbackIndex(-2, 3))
        assertEquals(2, ViewerPaging.fallbackIndex(9, 3))
        assertEquals(1, ViewerPaging.fallbackIndex(1, 3))
    }
}
