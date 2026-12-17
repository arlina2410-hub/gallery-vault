package com.example.gallerypoc.feature.gallery.settings

import com.example.gallerypoc.core.database.dao.AlbumSummaryRow
import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenAlbumsPolicyTest {
    private fun album(id: String, name: String) = AlbumSummaryRow(
        bucketId = id,
        bucketName = name,
        itemCount = 1,
        latestSortTimeMs = 0L,
        coverVolumeName = null,
        coverMediaStoreId = null,
        coverContentUri = null,
        coverGenerationModified = null,
        coverDateModifiedSec = null,
    )

    @Test
    fun keepsOnlyHiddenAlbumsSortedByDisplayName() {
        val albums = listOf(
            album("b", "Trips"),
            album("a", "camera"),
            album("c", "Screenshots"),
        )
        val hidden = HiddenAlbumsPolicy.hidden(albums, setOf("b", "a", "missing"))
        assertEquals(listOf("a", "b"), hidden.map { it.bucketId })
        assertEquals(listOf("camera", "Trips"), hidden.map { it.bucketName })
    }

    @Test
    fun returnsEmptyWhenNothingHidden() {
        val albums = listOf(album("a", "Camera"))
        assertEquals(emptyList<AlbumSummaryRow>(), HiddenAlbumsPolicy.hidden(albums, emptySet()))
    }
}
