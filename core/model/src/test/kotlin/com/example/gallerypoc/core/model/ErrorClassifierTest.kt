package com.example.gallerypoc.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * T0-9: one test per row of the PRD §8.4 classifier table, plus the backoff schedule and
 * clock-driven `next_retry_at_ms` math.
 */
class ErrorClassifierTest {
    private val now = 1_700_000_000_000L
    private val clock = FakeClock(now)
    private val classifier = ErrorClassifier(clock = clock, jitter = NoJitter)

    @Test
    fun authorizationLeavingReadyMapsToAuthRequired() {
        val result = classifier.classify(
            ProviderError(code = null, message = "authorization state left Ready: LoggingOut", kind = ProviderErrorKind.AUTHORIZATION),
        )

        assertEquals(BackupState.AUTH_REQUIRED, result.state)
        assertNull(result.nextRetryAtMs)
        assertEquals(0, result.retryCount)
    }

    @Test
    fun floodWaitUnderscoreIsParsed() {
        val result = classifier.classify(ProviderError(429, "FLOOD_WAIT_37", ProviderErrorKind.API))

        assertEquals(BackupState.RATE_LIMITED, result.state)
        assertEquals(37_000L, result.backoffMs)
        assertEquals(now + 37_000L, result.nextRetryAtMs)
    }

    @Test
    fun floodWaitRetryAfterTextIsParsed() {
        val result = classifier.classify(
            ProviderError(429, "Too Many Requests: retry after 37", ProviderErrorKind.API),
        )

        assertEquals(BackupState.RATE_LIMITED, result.state)
        assertEquals(37_000L, result.backoffMs)
        assertEquals(now + 37_000L, result.nextRetryAtMs)
    }

    @Test
    fun floodWaitWithoutNumberDefaultsToSixtySeconds() {
        val result = classifier.classify(ProviderError(429, "Too Many Requests", ProviderErrorKind.API))

        assertEquals(BackupState.RATE_LIMITED, result.state)
        assertEquals(60_000L, result.backoffMs)
        assertEquals(now + 60_000L, result.nextRetryAtMs)
    }

    @Test
    fun floodWaitJitterIsTenPercentOfWait() {
        val jittered = ErrorClassifier(clock, Jitter { maxMs -> maxMs })

        val result = jittered.classify(ProviderError(429, "FLOOD_WAIT_100", ProviderErrorKind.API))

        assertEquals(100_000L + 10_000L, result.backoffMs)
    }

    @Test
    fun floodWaitJitterIsCappedAtThirtySeconds() {
        val jittered = ErrorClassifier(clock, Jitter { maxMs -> maxMs })

        val result = jittered.classify(ProviderError(429, "FLOOD_WAIT_3600", ProviderErrorKind.API))

        assertEquals(3_600_000L + 30_000L, result.backoffMs)
    }

    @Test
    fun sizeErrorAtNinetyPercentOfFreeLimitIsTooLarge() {
        val result = classifier.classify(
            ProviderError(400, "FILE_PARTS_INVALID", ProviderErrorKind.API),
            fileSizeBytes = SizeLimits.FREE_MAX_BYTES * 90 / 100,
            sizeLimitBytes = SizeLimits.FREE_MAX_BYTES,
        )

        assertEquals(BackupState.UNSUPPORTED_TOO_LARGE, result.state)
        assertNull(result.nextRetryAtMs)
    }

    @Test
    fun sizeTextErrorUsesTheSameNinetyPercentRule() {
        val result = classifier.classify(
            ProviderError(400, "Requested file is too big", ProviderErrorKind.API),
            fileSizeBytes = SizeLimits.FREE_MAX_BYTES * 90 / 100,
            sizeLimitBytes = SizeLimits.FREE_MAX_BYTES,
        )

        assertEquals(BackupState.UNSUPPORTED_TOO_LARGE, result.state)
    }

    @Test
    fun sizeErrorBelowNinetyPercentIsAnOther400() {
        val result = classifier.classify(
            ProviderError(400, "FILE_PARTS_INVALID", ProviderErrorKind.API),
            fileSizeBytes = SizeLimits.FREE_MAX_BYTES * 90 / 100 - 1,
            sizeLimitBytes = SizeLimits.FREE_MAX_BYTES,
        )

        assertEquals(BackupState.NEEDS_ATTENTION, result.state)
    }

    @Test
    fun sizeRuleUsesThePremiumLimitWhenGiven() {
        val sizeBytes = 3_000_000_000L

        val free = classifier.classify(
            ProviderError(400, "FILE_PARTS_INVALID", ProviderErrorKind.API),
            fileSizeBytes = sizeBytes,
            sizeLimitBytes = SizeLimits.FREE_MAX_BYTES,
        )
        val premium = classifier.classify(
            ProviderError(400, "FILE_PARTS_INVALID", ProviderErrorKind.API),
            fileSizeBytes = sizeBytes,
            sizeLimitBytes = SizeLimits.PREMIUM_MAX_BYTES,
        )

        assertEquals(BackupState.UNSUPPORTED_TOO_LARGE, free.state)
        assertEquals(BackupState.NEEDS_ATTENTION, premium.state)
    }

    @Test
    fun other400MapsToNeedsAttention() {
        val result = classifier.classify(ProviderError(400, "MEDIA_INVALID", ProviderErrorKind.API))

        assertEquals(BackupState.NEEDS_ATTENTION, result.state)
        assertNull(result.nextRetryAtMs)
    }

    @Test
    fun forbiddenOnPrivateChannelLosesRemoteAccess() {
        val result = classifier.classify(
            ProviderError(403, "CHAT_WRITE_FORBIDDEN", ProviderErrorKind.API),
            destination = DestinationType.PRIVATE_CHANNEL,
        )

        assertEquals(BackupState.REMOTE_ACCESS_LOST, result.state)
        assertNull(result.nextRetryAtMs)
    }

    @Test
    fun channelPrivateOnPrivateChannelLosesRemoteAccess() {
        val result = classifier.classify(
            ProviderError(403, "CHANNEL_PRIVATE", ProviderErrorKind.API),
            destination = DestinationType.PRIVATE_CHANNEL,
        )

        assertEquals(BackupState.REMOTE_ACCESS_LOST, result.state)
    }

    @Test
    fun forbiddenOnSavedMessagesIsNotRemoteAccessLost() {
        // PRD §8.4 scopes this row to non-Saved-Messages destinations; it falls to "unknown".
        val result = classifier.classify(
            ProviderError(403, "CHAT_WRITE_FORBIDDEN", ProviderErrorKind.API),
            destination = DestinationType.SAVED_MESSAGES,
        )

        assertNotEquals(BackupState.REMOTE_ACCESS_LOST, result.state)
        assertEquals(BackupState.FAILED_RETRYABLE, result.state)
    }

    @Test
    fun timeoutIsRetryable() {
        val result = classifier.classify(ProviderError(null, "request timed out", ProviderErrorKind.TIMEOUT))

        assertEquals(BackupState.FAILED_RETRYABLE, result.state)
        assertEquals(30_000L, result.backoffMs)
        assertEquals(now + 30_000L, result.nextRetryAtMs)
    }

    @Test
    fun networkErrorIsRetryable() {
        val result = classifier.classify(ProviderError(null, "connection reset by peer", ProviderErrorKind.NETWORK))

        assertEquals(BackupState.FAILED_RETRYABLE, result.state)
        assertEquals(30_000L, result.backoffMs)
    }

    @Test
    fun fiveHundredIsRetryable() {
        val result = classifier.classify(ProviderError(502, "Internal Server Error", ProviderErrorKind.API))

        assertEquals(BackupState.FAILED_RETRYABLE, result.state)
        assertEquals(30_000L, result.backoffMs)
    }

    @Test
    fun stagingIoIsRetryable() {
        val result = classifier.classify(ProviderError(null, "copy into staging failed", ProviderErrorKind.STAGING_IO))

        assertEquals(BackupState.FAILED_RETRYABLE, result.state)
        assertNull(result.pauseReason)
    }

    @Test
    fun diskFullPausesForLowStorage() {
        val result = classifier.classify(ProviderError(null, "No space left on device", ProviderErrorKind.DISK_FULL))

        assertEquals(BackupState.PAUSED_CONSTRAINTS, result.state)
        assertEquals(PauseReason.LOW_STORAGE, result.pauseReason)
        assertNull(result.nextRetryAtMs)
    }

    @Test
    fun unknownErrorRetriesThreeTimesThenNeedsAttention() {
        val first = classifier.classify(ProviderError(null, "something odd", ProviderErrorKind.UNKNOWN))
        val second = classifier.classify(ProviderError(null, "something odd", ProviderErrorKind.UNKNOWN), priorRetries = 1)
        val third = classifier.classify(ProviderError(null, "something odd", ProviderErrorKind.UNKNOWN), priorRetries = 2)
        val exhausted = classifier.classify(ProviderError(null, "something odd", ProviderErrorKind.UNKNOWN), priorRetries = 3)

        assertEquals(BackupState.FAILED_RETRYABLE, first.state)
        assertEquals(BackupState.FAILED_RETRYABLE, second.state)
        assertEquals(BackupState.FAILED_RETRYABLE, third.state)
        assertEquals(600_000L, third.backoffMs)
        assertEquals(BackupState.NEEDS_ATTENTION, exhausted.state)
        assertNull(exhausted.nextRetryAtMs)
    }

    @Test
    fun transientBackoffScheduleIsCappedAndEightRetriesAreAllowed() {
        val expectedDelays = listOf(
            30_000L,
            120_000L,
            600_000L,
            1_800_000L,
            7_200_000L,
            21_600_000L,
            21_600_000L,
            21_600_000L,
        )
        expectedDelays.forEachIndexed { priorRetries, delay ->
            val result = classifier.classify(
                ProviderError(500, "Internal Server Error", ProviderErrorKind.API),
                priorRetries = priorRetries,
            )

            assertEquals(BackupState.FAILED_RETRYABLE, result.state)
            assertEquals(delay, result.backoffMs)
            assertEquals(clock.nowMs() + delay, result.nextRetryAtMs)
            assertEquals(priorRetries + 1, result.retryCount)
        }

        val exhausted = classifier.classify(
            ProviderError(500, "Internal Server Error", ProviderErrorKind.API),
            priorRetries = 8,
        )
        assertEquals(BackupState.NEEDS_ATTENTION, exhausted.state)
        assertNull(exhausted.backoffMs)
        assertNull(exhausted.nextRetryAtMs)
        assertEquals(8, exhausted.retryCount)
    }

    @Test
    fun nextRetryAtMsUsesTheInjectedClockNow() {
        val first = classifier.classify(ProviderError(500, "Internal Server Error", ProviderErrorKind.API))
        clock.advanceBy(30_000L)
        val second = classifier.classify(
            ProviderError(500, "Internal Server Error", ProviderErrorKind.API),
            priorRetries = 1,
        )

        assertEquals(now + 30_000L, first.nextRetryAtMs)
        assertEquals(now + 30_000L + 120_000L, second.nextRetryAtMs)
    }
}
