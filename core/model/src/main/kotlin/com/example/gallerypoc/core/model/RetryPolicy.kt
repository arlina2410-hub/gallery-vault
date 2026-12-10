package com.example.gallerypoc.core.model

/**
 * Capped exponential backoff from PRD §8.4: 30 s, 2 m, 10 m, 30 m, 2 h, then a 6 h cap.
 */
object RetryPolicy {
    private val BACKOFF_MS = longArrayOf(30_000L, 120_000L, 600_000L, 1_800_000L, 7_200_000L, 21_600_000L)

    /** Transient failures stop retrying after this many retries (PRD §8.4). */
    const val MAX_RETRIES = 8

    /** Unknown failures stop retrying after this many retries (PRD §8.4). */
    const val MAX_UNKNOWN_RETRIES = 3

    /** Delay before the next retry, given the number of retries already made. */
    fun backoffMs(priorRetries: Int): Long = BACKOFF_MS[priorRetries.coerceIn(0, BACKOFF_MS.lastIndex)]

    fun canRetry(priorRetries: Int, maxRetries: Int = MAX_RETRIES): Boolean = priorRetries < maxRetries
}
