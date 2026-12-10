package com.example.gallerypoc.core.backup.codec

import java.io.InputStream
import java.io.OutputStream

/**
 * Transforms outbound bytes and inbound bytes (PRD §4.3). Phase 0 uses [IdentityCodec];
 * Option B replaces it with a streaming AEAD without touching the upload engine.
 */
interface ObjectCodec {
    fun encode(source: InputStream, sink: OutputStream)

    fun decode(source: InputStream, sink: OutputStream)
}

/** Passthrough codec for the Phase 0 unencrypted mode (D-05). */
object IdentityCodec : ObjectCodec {
    override fun encode(source: InputStream, sink: OutputStream) = copy(source, sink)

    override fun decode(source: InputStream, sink: OutputStream) = copy(source, sink)

    private fun copy(source: InputStream, sink: OutputStream) {
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            val read = source.read(buffer)
            if (read < 0) break
            sink.write(buffer, 0, read)
        }
        sink.flush()
    }

    /** PRD §10.3: fixed 64 KiB buffers, never `readBytes()` on media. */
    private const val BUFFER_BYTES = 64 * 1024
}
