package com.example.gallerypoc.core.backup.codec

/**
 * Remote metadata carried in the `#gv_v1` message caption (PRD §8.3).
 *
 * Contains only the durable identity of the object and its display metadata. GPS, serials,
 * phone numbers and any other PII are never part of this type.
 */
data class CaptionV1(
    val txId: String,
    val blobSha256: String,
    val sizeBytes: Long,
    val timestampMs: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long?,
    val mimeType: String,
    val album: String?,
    val displayName: String?,
)

/** Encode/decode of the remote metadata caption (PRD §4.3). */
interface CaptionCodec {
    fun encode(caption: CaptionV1): String

    /** Returns null for a non-GalleryVault caption or a malformed one. Callers count and skip. */
    fun decode(raw: String): CaptionV1?
}

/**
 * Plaintext `#gv_v1` protocol (PRD §8.3): compact JSON, stable key order, at most 1,024
 * characters. When it does not fit, `name` is dropped first and then `album`.
 */
object CaptionV1Codec : CaptionCodec {
    const val TAG = "#gv_v1"
    const val MAX_CHARS = 1024

    private const val SEPARATOR = " "
    private const val FLAG_NONE = 0
    private const val FLAG_ALBUM = 1
    private const val FLAG_NAME = 2
    private const val FLAG_BOTH = 3

    override fun encode(caption: CaptionV1): String {
        // §8.3 order: drop name, then album.
        val variants = intArrayOf(FLAG_BOTH, FLAG_ALBUM, FLAG_NONE)
        for (flags in variants) {
            val encoded = build(caption, flags)
            if (encoded.length <= MAX_CHARS) return encoded
        }
        throw IllegalArgumentException("CaptionV1 exceeds $MAX_CHARS characters with name and album dropped")
    }

    override fun decode(raw: String): CaptionV1? {
        if (raw.length > MAX_CHARS) return null
        if (!raw.startsWith(TAG) || raw.length <= TAG.length) return null
        if (!raw[TAG.length].isWhitespace()) return null

        val fields = JsonObjectReader(raw.substring(TAG.length).trimStart()).readObjectOrNull() ?: return null

        val txId = fields.string("tx")?.takeIf { it.isNotBlank() } ?: return null
        val sha256 = fields.string("sha256")?.takeIf(::isLowerSha256Hex) ?: return null
        val sizeBytes = fields.long("sz")?.takeIf { it >= 0 } ?: return null
        val timestampMs = fields.long("ts")?.takeIf { it >= 0 } ?: return null
        val width = fields.int("w")?.takeIf { it >= 0 } ?: return null
        val height = fields.int("h")?.takeIf { it >= 0 } ?: return null
        val mimeType = fields.string("type")?.takeIf { it.isNotBlank() } ?: return null
        val durationMs = when (val value = fields["dur"]) {
            null, JsonValue.Null -> null
            is JsonValue.Number -> value.raw.toLongOrNull()?.takeIf { it >= 0 } ?: return null
            else -> return null
        }

        // Unknown keys are ignored; a known optional key must be null or a string.
        val album = when (val value = fields["album"]) {
            null, JsonValue.Null -> null
            is JsonValue.Text -> value.value
            else -> return null
        }
        val displayName = when (val value = fields["name"]) {
            null, JsonValue.Null -> null
            is JsonValue.Text -> value.value
            else -> return null
        }

        return CaptionV1(
            txId = txId,
            blobSha256 = sha256,
            sizeBytes = sizeBytes,
            timestampMs = timestampMs,
            width = width,
            height = height,
            durationMs = durationMs,
            mimeType = mimeType,
            album = album,
            displayName = displayName,
        )
    }

    private fun build(caption: CaptionV1, flags: Int): String = buildString {
        append(TAG).append(SEPARATOR).append('{')
        append("\"tx\":").appendQuoted(caption.txId)
        append(",\"sha256\":").appendQuoted(caption.blobSha256)
        append(",\"sz\":").append(caption.sizeBytes)
        append(",\"ts\":").append(caption.timestampMs)
        append(",\"w\":").append(caption.width)
        append(",\"h\":").append(caption.height)
        append(",\"dur\":").append(caption.durationMs ?: "null")
        append(",\"type\":").appendQuoted(caption.mimeType)
        if (flags and FLAG_ALBUM != 0) {
            append(",\"album\":").appendNullableQuoted(caption.album)
        }
        if (flags and FLAG_NAME != 0) {
            append(",\"name\":").appendNullableQuoted(caption.displayName)
        }
        append('}')
    }
}

private fun StringBuilder.appendNullableQuoted(value: String?) {
    if (value == null) append("null") else appendQuoted(value)
}

private fun StringBuilder.appendQuoted(value: String) {
    append('"')
    for (ch in value) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else ->
                if (ch < ' ') {
                    append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
        }
    }
    append('"')
}

private fun isLowerSha256Hex(value: String): Boolean =
    value.length == SHA256_HEX_LENGTH && value.all { it in '0'..'9' || it in 'a'..'f' }

private const val SHA256_HEX_LENGTH = 64

private fun Map<String, JsonValue>.string(key: String): String? =
    (this[key] as? JsonValue.Text)?.value

private fun Map<String, JsonValue>.long(key: String): Long? =
    (this[key] as? JsonValue.Number)?.raw?.toLongOrNull()

private fun Map<String, JsonValue>.int(key: String): Int? =
    (this[key] as? JsonValue.Number)?.raw?.toIntOrNull()

private sealed interface JsonValue {
    data class Text(val value: String) : JsonValue

    data class Number(val raw: String) : JsonValue

    data object Null : JsonValue

    /** Booleans, arrays and nested objects: tolerated only under unknown keys. */
    data object Other : JsonValue
}

/**
 * Minimal JSON object reader. It accepts any well-formed object but only materializes the
 * values this codec understands; nested values under unknown keys are skipped. Total order of
 * keys is irrelevant to parsing (the writer keeps the stable order from §8.3).
 */
private class JsonObjectReader(private val text: String) {
    private var position = 0

    fun readObjectOrNull(): Map<String, JsonValue>? {
        skipWhitespace()
        if (!consume('{')) return null

        val fields = LinkedHashMap<String, JsonValue>()
        skipWhitespace()
        if (consume('}')) return if (atEnd()) fields else null

        while (true) {
            skipWhitespace()
            val key = readString() ?: return null
            skipWhitespace()
            if (!consume(':')) return null
            skipWhitespace()
            fields[key] = readValue() ?: return null
            skipWhitespace()
            when {
                consume(',') -> Unit
                consume('}') -> return if (atEnd()) fields else null
                else -> return null
            }
        }
    }

    private fun readValue(): JsonValue? = when {
        peek() == '"' -> readString()?.let(JsonValue::Text)
        peek() == 'n' -> if (consumeWord("null")) JsonValue.Null else null
        peek() == 't' -> if (consumeWord("true")) JsonValue.Other else null
        peek() == 'f' -> if (consumeWord("false")) JsonValue.Other else null
        peek() == '-' || peek()?.isDigit() == true -> readNumber()?.let(JsonValue::Number)
        peek() == '{' || peek() == '[' -> if (skipContainer()) JsonValue.Other else null
        else -> null
    }

    private fun readString(): String? {
        if (!consume('"')) return null
        val builder = StringBuilder()
        while (position < text.length) {
            val ch = text[position++]
            when (ch) {
                '"' -> return builder.toString()
                '\\' -> {
                    if (position >= text.length) return null
                    when (val escaped = text[position++]) {
                        '"', '\\', '/' -> builder.append(escaped)
                        'b' -> builder.append('\b')
                        'f' -> builder.append('\u000C')
                        'n' -> builder.append('\n')
                        'r' -> builder.append('\r')
                        't' -> builder.append('\t')
                        'u' -> {
                            if (position + 4 > text.length) return null
                            val hex = text.substring(position, position + 4)
                            val code = hex.toIntOrNull(16)?.takeIf { it >= 0 } ?: return null
                            builder.append(code.toChar())
                            position += 4
                        }
                        else -> return null
                    }
                }
                else -> {
                    if (ch < ' ') return null
                    builder.append(ch)
                }
            }
        }
        return null
    }

    private fun readNumber(): String? {
        val start = position
        consume('-')
        if (consume('0')) {
            // Leading zeros are invalid JSON; do not consume more digits.
        } else if (consumeDigits() == 0) {
            position = start
            return null
        }
        if (consume('.')) {
            if (consumeDigits() == 0) {
                position = start
                return null
            }
        }
        if (peek() == 'e' || peek() == 'E') {
            position++
            if (peek() == '+' || peek() == '-') position++
            if (consumeDigits() == 0) {
                position = start
                return null
            }
        }
        return text.substring(start, position)
    }

    private fun skipContainer(): Boolean {
        val open = peek() ?: return false
        if (open != '{' && open != '[') return false
        var depth = 0
        while (position < text.length) {
            when (val ch = text[position]) {
                '"' -> {
                    if (readString() == null) return false
                }
                '{', '[' -> {
                    depth++
                    position++
                }
                '}', ']' -> {
                    depth--
                    position++
                    if (depth == 0) return true
                }
                else -> position++
            }
        }
        return false
    }

    private fun consumeDigits(): Int {
        val start = position
        while (peek()?.isDigit() == true) position++
        return position - start
    }

    private fun consume(expected: Char): Boolean {
        if (peek() != expected) return false
        position++
        return true
    }

    private fun consumeWord(word: String): Boolean {
        if (!text.startsWith(word, position)) return false
        position += word.length
        return true
    }

    private fun peek(): Char? = text.getOrNull(position)

    private fun skipWhitespace() {
        while (peek()?.isWhitespace() == true) position++
    }

    private fun atEnd(): Boolean {
        skipWhitespace()
        return position == text.length
    }
}
