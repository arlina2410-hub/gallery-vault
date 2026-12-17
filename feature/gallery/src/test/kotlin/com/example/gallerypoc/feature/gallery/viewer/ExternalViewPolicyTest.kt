package com.example.gallerypoc.feature.gallery.viewer

import com.example.gallerypoc.core.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalViewPolicyTest {
    @Test
    fun acceptsImageAndVideoViewIntents() {
        val image = ExternalViewPolicy.parse(
            action = ExternalViewPolicy.ACTION_VIEW,
            uri = "content://media/external/images/media/7",
            mimeType = "IMAGE/JPEG",
        )
        assertEquals(
            ExternalViewRequest(
                uri = "content://media/external/images/media/7",
                mimeType = "image/jpeg",
                mediaType = MediaType.PHOTO,
            ),
            image,
        )
        val video = ExternalViewPolicy.parse(
            action = ExternalViewPolicy.ACTION_VIEW,
            uri = " content://provider/video/1 ",
            mimeType = "video/mp4",
        )
        assertEquals(
            ExternalViewRequest(
                uri = "content://provider/video/1",
                mimeType = "video/mp4",
                mediaType = MediaType.VIDEO,
            ),
            video,
        )
    }

    @Test
    fun rejectsOtherActionsMissingDataAndUnsupportedTypes() {
        assertNull(ExternalViewPolicy.parse("android.intent.action.SEND", "content://x/1", "image/jpeg"))
        assertNull(ExternalViewPolicy.parse(ExternalViewPolicy.ACTION_VIEW, null, "image/jpeg"))
        assertNull(ExternalViewPolicy.parse(ExternalViewPolicy.ACTION_VIEW, "  ", "image/jpeg"))
        assertNull(ExternalViewPolicy.parse(ExternalViewPolicy.ACTION_VIEW, "content://x/1", null))
        assertNull(ExternalViewPolicy.parse(ExternalViewPolicy.ACTION_VIEW, "content://x/1", "text/plain"))
        assertNull(ExternalViewPolicy.parse(ExternalViewPolicy.ACTION_VIEW, "content://x/1", "audio/mpeg"))
    }

    @Test
    fun syntheticEntityCarriesUriAndTypeWithoutDatabaseIdentity() {
        val request = ExternalViewRequest(
            uri = "content://provider/photo/42",
            mimeType = "image/png",
            mediaType = MediaType.PHOTO,
        )
        val entity = request.toEntity()
        assertEquals("external", entity.volumeName)
        assertEquals(request.uri, entity.contentUri)
        assertEquals("image/png", entity.mimeType)
        assertEquals(MediaType.PHOTO, entity.mediaType)
        assertEquals(request.uri.hashCode().toLong(), entity.mediaStoreId)
    }
}
