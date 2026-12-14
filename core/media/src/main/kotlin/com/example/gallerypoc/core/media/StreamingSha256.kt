package com.example.gallerypoc.core.media

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/**
 * Streaming SHA-256 with a fixed 64 KiB buffer (PRD §8.2, §10.3). The whole file is never held
 * in memory; the digest and one reusable buffer are all the state it needs.
 */
object StreamingSha256 {
    const val BUFFER_BYTES: Int = 64 * 1024

    data class Hash(val sha256: String, val bytes: Long)

    fun hash(input: InputStream): String = hashWithSize(input).sha256

    fun hash(file: File): String = file.inputStream().use { hash(it) }

    fun hashWithSize(input: InputStream): Hash = copyAndHash(input, output = null)

    /** Streams [input] to [output] (when present) with the same 64 KiB buffer used for hashing. */
    fun copyAndHash(input: InputStream, output: OutputStream?): Hash {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_BYTES)
        var totalBytes = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            digest.update(buffer, 0, read)
            output?.write(buffer, 0, read)
            totalBytes += read
        }
        output?.flush()
        return Hash(toHex(digest.digest()), totalBytes)
    }

    private fun toHex(bytes: ByteArray): String {
        val hex = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xFF
            out[i * 2] = hex[value ushr 4]
            out[i * 2 + 1] = hex[value and 0x0F]
        }
        return String(out)
    }
}
