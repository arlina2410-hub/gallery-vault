package com.example.gallerypoc.core.backup.codec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionV1CodecTest {
    @Test
    fun `round trips the full metadata set`() {
        val caption = caption()

        val decoded = CaptionV1Codec.decode(CaptionV1Codec.encode(caption))

        assertEquals(caption, decoded)
    }

    @Test
    fun `emits the stable PRD 8_3 key order`() {
        val encoded = CaptionV1Codec.encode(caption())

        assertEquals(
            "#gv_v1 {\"tx\":\"tx-1\",\"sha256\":\"$SHA\",\"sz\":3145728,\"ts\":1796806800000," +
                "\"w\":4032,\"h\":3024,\"dur\":12500,\"type\":\"image/jpeg\"," +
                "\"album\":\"Camera\",\"name\":\"PXL_20261209_090000.jpg\"}",
            encoded,
        )
    }

    @Test
    fun `round trips unicode names`() {
        val caption = caption(
            album = "Fotos Ünïcødé",
            displayName = "写真 名前 📷 (1).jpg",
        )

        val decoded = CaptionV1Codec.decode(CaptionV1Codec.encode(caption))

        assertEquals(caption, decoded)
    }

    @Test
    fun `escapes control characters and quotes`() {
        val caption = caption(album = "a\"b\\c\nd", displayName = "tab\there")

        val encoded = CaptionV1Codec.encode(caption)
        val decoded = CaptionV1Codec.decode(encoded)

        assertTrue(encoded.contains("\\\""))
        assertTrue(encoded.contains("\\n"))
        assertEquals(caption, decoded)
    }

    @Test
    fun `drops name first when the caption is too long`() {
        val caption = caption(album = "Camera", displayName = "n".repeat(1_500))

        val encoded = CaptionV1Codec.encode(caption)
        val decoded = CaptionV1Codec.decode(encoded)

        assertEquals(CaptionV1Codec.MAX_CHARS, 1_024)
        assertTrue(encoded.length <= CaptionV1Codec.MAX_CHARS)
        assertNull(decoded?.displayName)
        assertEquals("Camera", decoded?.album)
    }

    @Test
    fun `drops album when dropping name is not enough`() {
        val caption = caption(album = "a".repeat(1_500), displayName = "n".repeat(1_500))

        val encoded = CaptionV1Codec.encode(caption)
        val decoded = CaptionV1Codec.decode(encoded)

        assertTrue(encoded.length <= CaptionV1Codec.MAX_CHARS)
        assertNull(decoded?.displayName)
        assertNull(decoded?.album)
    }

    @Test
    fun `tolerates unknown keys including nested values`() {
        val encoded = CaptionV1Codec.encode(caption())
        val withUnknown = encoded.removeSuffix("}") +
            ",\"future\":{\"a\":[1,true,null,\"x\"]},\"other\":42}"

        val decoded = CaptionV1Codec.decode(withUnknown)

        assertEquals(caption(), decoded)
    }

    @Test
    fun `never emits keys beyond the protocol`() {
        val encoded = CaptionV1Codec.encode(caption())

        val keys = Regex("\"([a-zA-Z0-9_]+)\":").findAll(encoded)
            .map { it.groupValues[1] }
            .toSet()

        assertEquals(
            setOf("tx", "sha256", "sz", "ts", "w", "h", "dur", "type", "album", "name"),
            keys,
        )
        assertFalse(encoded.contains("gps", ignoreCase = true))
        assertFalse(encoded.contains("lat", ignoreCase = true))
        assertFalse(encoded.contains("lon", ignoreCase = true))
    }

    @Test
    fun `duration can be null or absent`() {
        val withNull = CaptionV1Codec.encode(caption(durationMs = null))
        val withoutKey = withNull.replace("\"dur\":null,", "")

        assertNull(CaptionV1Codec.decode(withNull)?.durationMs)
        assertNull(CaptionV1Codec.decode(withoutKey)?.durationMs)
        assertEquals(caption(durationMs = null).copy(durationMs = null), CaptionV1Codec.decode(withoutKey))
    }

    @Test
    fun `rejects malformed and foreign captions`() {
        val encoded = CaptionV1Codec.encode(caption())
        val malformed = listOf(
            "",
            "hello",
            "#gv_v100 {\"tx\":\"x\"}",
            "#gv_v1",
            "#gv_v1 ",
            "#gv_v1 {",
            "#gv_v1 {}",
            "#gv_v1 {\"tx\":\"t\"",
            "#gv_v1 {\"tx\":\"t\"} trailing",
            encoded.replace(SHA, "not-a-sha"),
            encoded.replace(SHA, SHA.uppercase()),
            encoded.replace("\"sz\":3145728", "\"sz\":-1"),
            encoded.replace("\"w\":4032", "\"w\":\"4032\""),
            encoded.replace("\"ts\":1796806800000", "\"ts\":1.5"),
            encoded.replace("\"type\":\"image/jpeg\",", ""),
            encoded.replace("\"dur\":12500", "\"dur\":-5"),
            encoded.replace("\"album\":\"Camera\"", "\"album\":{\"x\":1}"),
        )

        malformed.forEach { raw ->
            assertNull("Expected null for: $raw", CaptionV1Codec.decode(raw))
        }
    }

    @Test
    fun `accepts an overlong raw caption as malformed`() {
        assertNull(CaptionV1Codec.decode("#gv_v1 " + " ".repeat(CaptionV1Codec.MAX_CHARS)))
    }

    private fun caption(
        album: String? = "Camera",
        displayName: String? = "PXL_20261209_090000.jpg",
        durationMs: Long? = 12_500,
    ) = CaptionV1(
        txId = "tx-1",
        blobSha256 = SHA,
        sizeBytes = 3_145_728,
        timestampMs = 1_796_806_800_000,
        width = 4_032,
        height = 3_024,
        durationMs = durationMs,
        mimeType = "image/jpeg",
        album = album,
        displayName = displayName,
    )

    private companion object {
        private const val SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    }
}
