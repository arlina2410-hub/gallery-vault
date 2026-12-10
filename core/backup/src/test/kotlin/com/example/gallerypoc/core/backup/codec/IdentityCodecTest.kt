package com.example.gallerypoc.core.backup.codec

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class IdentityCodecTest {
    @Test
    fun `encode and decode are passthrough round trips`() {
        val input = ByteArray(131_071) { (it * 31 % 256).toByte() }

        val encoded = ByteArrayOutputStream().also {
            IdentityCodec.encode(ByteArrayInputStream(input), it)
        }.toByteArray()
        val decoded = ByteArrayOutputStream().also {
            IdentityCodec.decode(ByteArrayInputStream(encoded), it)
        }.toByteArray()

        assertArrayEquals(input, encoded)
        assertArrayEquals(input, decoded)
    }
}
