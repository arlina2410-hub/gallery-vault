package com.example.gallerypoc.core.model

/**
 * Telegram's upload size limits (PRD §8.2, G24). These come from the upload part-count limit,
 * not from 2/4 GiB; the server error is always authoritative.
 */
object SizeLimits {
    const val FREE_MAX_BYTES = 2_097_152_000L
    const val PREMIUM_MAX_BYTES = 4_194_304_000L

    /** A size error counts as "too large" at this percentage of the account limit (PRD §8.4). */
    const val SOFT_LIMIT_PERCENT = 90

    fun maxBytes(isPremium: Boolean): Long = if (isPremium) PREMIUM_MAX_BYTES else FREE_MAX_BYTES

    /** Soft pre-check: above the account limit, do not start the upload. */
    fun exceedsLimit(sizeBytes: Long, isPremium: Boolean): Boolean = sizeBytes > maxBytes(isPremium)

    /** PRD §8.4 size-error test: `file >= 90 % of limit`. */
    fun isNearLimit(sizeBytes: Long, isPremium: Boolean): Boolean =
        sizeBytes * 100 >= maxBytes(isPremium) * SOFT_LIMIT_PERCENT
}
