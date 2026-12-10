package com.example.gallerypoc.core.model

import kotlin.random.Random

/** Injected jitter source; returns a value in `[0, maxMs]`. */
fun interface Jitter {
    fun nextMs(maxMs: Long): Long
}

/** Deterministic jitter for tests. */
object NoJitter : Jitter {
    override fun nextMs(maxMs: Long): Long = 0L
}

/** Production jitter: uniform in `[0, maxMs]`. */
object RandomJitter : Jitter {
    override fun nextMs(maxMs: Long): Long = if (maxMs <= 0L) 0L else Random.nextLong(maxMs + 1)
}

/**
 * Result of applying PRD §8.4 to one failure.
 *
 * [retryCount] is the value to persist in `backup_records.retry_count`. Non-retry outcomes
 * (auth, access lost, too large, rate limit, pause, attention) keep the previous count so they
 * do not consume the transient retry budget.
 */
data class ClassifiedError(
    val state: BackupState,
    val retryCount: Int,
    val pauseReason: PauseReason? = null,
    val backoffMs: Long? = null,
    val nextRetryAtMs: Long? = null,
)

/**
 * Pure implementation of the PRD §8.4 table. Time comes from [clock]; jitter comes from [jitter].
 */
class ErrorClassifier(
    private val clock: Clock = SystemClock,
    private val jitter: Jitter = RandomJitter,
) {
    fun classify(
        error: ProviderError,
        destination: DestinationType = DestinationType.SAVED_MESSAGES,
        fileSizeBytes: Long = 0L,
        sizeLimitBytes: Long = SizeLimits.FREE_MAX_BYTES,
        priorRetries: Int = 0,
    ): ClassifiedError {
        val text = error.message
        val code = error.code

        // Authorization leaving Ready is a bulk engine event, never a per-item retry.
        if (error.kind == ProviderErrorKind.AUTHORIZATION) {
            return terminal(BackupState.AUTH_REQUIRED, priorRetries)
        }

        if (code == 429 || FLOOD_WAIT.containsMatchIn(text) || RETRY_AFTER.containsMatchIn(text)) {
            return rateLimited(text, priorRetries)
        }

        if (code == 400) {
            val tooLarge = SIZE_ERROR.containsMatchIn(text) &&
                fileSizeBytes * 100 >= sizeLimitBytes * SizeLimits.SOFT_LIMIT_PERCENT
            return terminal(
                state = if (tooLarge) BackupState.UNSUPPORTED_TOO_LARGE else BackupState.NEEDS_ATTENTION,
                priorRetries = priorRetries,
            )
        }

        // PRD §8.4 scopes 403 to non-Saved-Messages destinations; Saved Messages falls through.
        val forbidden = code == 403 || WRITE_FORBIDDEN.containsMatchIn(text)
        if (forbidden && destination != DestinationType.SAVED_MESSAGES) {
            return terminal(BackupState.REMOTE_ACCESS_LOST, priorRetries)
        }

        if (error.kind == ProviderErrorKind.DISK_FULL) {
            return ClassifiedError(
                state = BackupState.PAUSED_CONSTRAINTS,
                retryCount = priorRetries,
                pauseReason = PauseReason.LOW_STORAGE,
            )
        }

        val transient = error.kind == ProviderErrorKind.NETWORK ||
            error.kind == ProviderErrorKind.TIMEOUT ||
            error.kind == ProviderErrorKind.STAGING_IO ||
            (code != null && code in 500..599)
        if (transient) {
            return retry(priorRetries, RetryPolicy.MAX_RETRIES)
        }

        // Unknown: same backoff schedule, but it gives up much sooner (PRD §8.4, last row).
        return retry(priorRetries, RetryPolicy.MAX_UNKNOWN_RETRIES)
    }

    private fun rateLimited(text: String, priorRetries: Int): ClassifiedError {
        val waitSeconds = parseWaitSeconds(text) ?: DEFAULT_FLOOD_WAIT_SECONDS
        val waitMs = waitSeconds * 1000L
        val jitterMaxMs = minOf(waitMs / 10, MAX_JITTER_MS)
        val delayMs = waitMs + jitter.nextMs(jitterMaxMs)
        return ClassifiedError(
            state = BackupState.RATE_LIMITED,
            retryCount = priorRetries,
            backoffMs = delayMs,
            nextRetryAtMs = clock.nowMs() + delayMs,
        )
    }

    private fun retry(priorRetries: Int, maxRetries: Int): ClassifiedError {
        if (!RetryPolicy.canRetry(priorRetries, maxRetries)) {
            return terminal(BackupState.NEEDS_ATTENTION, priorRetries)
        }
        val delayMs = RetryPolicy.backoffMs(priorRetries)
        return ClassifiedError(
            state = BackupState.FAILED_RETRYABLE,
            retryCount = priorRetries + 1,
            backoffMs = delayMs,
            nextRetryAtMs = clock.nowMs() + delayMs,
        )
    }

    private fun terminal(state: BackupState, priorRetries: Int): ClassifiedError =
        ClassifiedError(state = state, retryCount = priorRetries)

    companion object {
        const val DEFAULT_FLOOD_WAIT_SECONDS = 60L
        const val MAX_JITTER_MS = 30_000L

        private val FLOOD_WAIT = Regex("FLOOD_WAIT_(\\d+)", RegexOption.IGNORE_CASE)
        private val RETRY_AFTER = Regex("retry after\\s+(\\d+)", RegexOption.IGNORE_CASE)
        private val SIZE_ERROR = Regex(
            "FILE_PARTS_INVALID|FILE_PART_TOO_BIG|FILE_TOO_BIG|too big|too large|file size",
            RegexOption.IGNORE_CASE,
        )
        private val WRITE_FORBIDDEN = Regex("CHAT_WRITE_FORBIDDEN|CHANNEL_PRIVATE", RegexOption.IGNORE_CASE)

        private fun parseWaitSeconds(text: String): Long? =
            (FLOOD_WAIT.find(text) ?: RETRY_AFTER.find(text))
                ?.groupValues
                ?.get(1)
                ?.toLongOrNull()
    }
}
