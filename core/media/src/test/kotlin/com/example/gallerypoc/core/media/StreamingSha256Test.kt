package com.example.gallerypoc.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.InputStream

class StreamingSha256Test {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `known vector abc`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            StreamingSha256.hash(ByteArrayInputStream("abc".toByteArray())),
        )
    }

    @Test
    fun `known vector empty input`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            StreamingSha256.hash(ByteArrayInputStream(ByteArray(0))),
        )
    }

    @Test
    fun `file hash matches stream hash and counts bytes`() {
        val bytes = ByteArray(300_000) { (it % 251).toByte() }
        val file = temp.newFile("vector.bin").apply { writeBytes(bytes) }

        val hashed = file.inputStream().use { StreamingSha256.hashWithSize(it) }

        assertEquals(bytes.size.toLong(), hashed.bytes)
        assertEquals(StreamingSha256.hash(ByteArrayInputStream(bytes)), hashed.sha256)
        assertEquals(file.length(), hashed.bytes)
    }

    @Test
    fun `200 MiB is hashed with bounded memory and 64 KiB reads`() {
        val totalBytes = 200L * 1024 * 1024
        val input = ZeroStream(totalBytes)
        System.gc()
        val before = usedMemory()

        val hashed = StreamingSha256.hashWithSize(input)

        System.gc()
        val after = usedMemory()
        assertEquals(totalBytes, hashed.bytes)
        assertTrue("read() requested more than 64 KiB", input.maxRequested <= StreamingSha256.BUFFER_BYTES)
        assertTrue(
            "hash retained ${after - before} bytes of heap",
            after - before < 64L * 1024 * 1024,
        )
    }

    private fun usedMemory(): Long {
        val runtime = Runtime.getRuntime()
        return runtime.totalMemory() - runtime.freeMemory()
    }

    private class ZeroStream(private var remaining: Long) : InputStream() {
        var maxRequested: Int = 0
            private set

        override fun read(): Int {
            if (remaining <= 0) return -1
            remaining--
            return 0
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            maxRequested = maxOf(maxRequested, length)
            if (remaining <= 0) return -1
            val count = minOf(length.toLong(), remaining).toInt()
            buffer.fill(0, offset, offset + count)
            remaining -= count
            return count
        }

        override fun close() = Unit
    }
}
