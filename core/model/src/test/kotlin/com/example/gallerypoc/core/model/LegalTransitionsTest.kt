package com.example.gallerypoc.core.model

import com.example.gallerypoc.core.model.TransitionResult.Allowed
import com.example.gallerypoc.core.model.TransitionResult.Illegal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T0-9: the full state × state matrix must equal the PRD §7.1 / §7.2 tables.
 * The expected maps below are an independent transcription of the PRD, not a reuse of
 * [LegalTransitions].
 */
class LegalTransitionsTest {
    private val expectedBackup: Map<BackupState, Set<BackupState>> = mapOf(
        BackupState.QUEUED to setOf(
            BackupState.STAGING,
            BackupState.PAUSED_CONSTRAINTS,
            BackupState.PAUSED_USER,
            BackupState.LOCAL_SOURCE_MISSING,
            BackupState.UNSUPPORTED_TOO_LARGE,
            BackupState.AUTH_REQUIRED,
            BackupState.REMOTE_ACCESS_LOST,
        ),
        BackupState.STAGING to setOf(
            BackupState.UPLOADING,
            BackupState.QUEUED,
            BackupState.LOCAL_SOURCE_MISSING,
            BackupState.PAUSED_CONSTRAINTS,
            BackupState.PAUSED_USER,
            BackupState.FAILED_RETRYABLE,
            BackupState.UNSUPPORTED_TOO_LARGE,
        ),
        BackupState.UPLOADING to setOf(
            BackupState.COMMITTING,
            BackupState.RECONCILIATION_REQUIRED,
            BackupState.RATE_LIMITED,
            BackupState.FAILED_RETRYABLE,
            BackupState.NEEDS_ATTENTION,
            BackupState.AUTH_REQUIRED,
            BackupState.UNSUPPORTED_TOO_LARGE,
            BackupState.REMOTE_ACCESS_LOST,
            BackupState.PAUSED_USER,
        ),
        BackupState.COMMITTING to setOf(
            BackupState.BACKED_UP,
            BackupState.RECONCILIATION_REQUIRED,
        ),
        BackupState.RECONCILIATION_REQUIRED to setOf(
            BackupState.BACKED_UP,
            BackupState.QUEUED,
            BackupState.FAILED_RETRYABLE,
            BackupState.AUTH_REQUIRED,
        ),
        BackupState.BACKED_UP to setOf(
            BackupState.INTEGRITY_VERIFIED,
            BackupState.REMOTE_MISSING,
            BackupState.REMOTE_ACCESS_LOST,
        ),
        BackupState.INTEGRITY_VERIFIED to setOf(
            BackupState.REMOTE_MISSING,
            BackupState.REMOTE_ACCESS_LOST,
        ),
        BackupState.RATE_LIMITED to setOf(
            BackupState.QUEUED,
            BackupState.PAUSED_USER,
        ),
        BackupState.FAILED_RETRYABLE to setOf(
            BackupState.QUEUED,
            BackupState.NEEDS_ATTENTION,
            BackupState.PAUSED_USER,
        ),
        BackupState.NEEDS_ATTENTION to setOf(BackupState.QUEUED),
        BackupState.UNSUPPORTED_TOO_LARGE to setOf(BackupState.QUEUED),
        BackupState.LOCAL_SOURCE_MISSING to setOf(BackupState.QUEUED),
        BackupState.PAUSED_CONSTRAINTS to setOf(BackupState.QUEUED, BackupState.PAUSED_USER),
        BackupState.PAUSED_USER to setOf(BackupState.QUEUED),
        BackupState.AUTH_REQUIRED to setOf(BackupState.QUEUED),
        BackupState.REMOTE_ACCESS_LOST to setOf(BackupState.QUEUED),
        BackupState.REMOTE_MISSING to setOf(BackupState.QUEUED),
    )

    private val expectedRestore: Map<RestoreState, Set<RestoreState>> = mapOf(
        RestoreState.PENDING to setOf(
            RestoreState.DOWNLOADING,
            RestoreState.FAILED_RETRYABLE,
            RestoreState.FAILED_PERMANENT,
            RestoreState.CANCELLED,
        ),
        RestoreState.DOWNLOADING to setOf(
            RestoreState.VERIFYING_HASH,
            RestoreState.FAILED_RETRYABLE,
            RestoreState.FAILED_PERMANENT,
            RestoreState.CANCELLED,
        ),
        RestoreState.VERIFYING_HASH to setOf(
            RestoreState.RESOLVING_CONFLICT,
            RestoreState.FAILED_RETRYABLE,
            RestoreState.FAILED_PERMANENT,
            RestoreState.CANCELLED,
        ),
        RestoreState.RESOLVING_CONFLICT to setOf(
            RestoreState.INSERTING,
            RestoreState.FAILED_RETRYABLE,
            RestoreState.FAILED_PERMANENT,
            RestoreState.CANCELLED,
        ),
        RestoreState.INSERTING to setOf(
            RestoreState.COMPLETED,
            RestoreState.FAILED_RETRYABLE,
            RestoreState.FAILED_PERMANENT,
            RestoreState.CANCELLED,
        ),
        RestoreState.FAILED_RETRYABLE to setOf(RestoreState.PENDING),
        RestoreState.COMPLETED to emptySet(),
        RestoreState.FAILED_PERMANENT to emptySet(),
        RestoreState.CANCELLED to emptySet(),
    )

    @Test
    fun backupMatrixMatchesPrdTable() {
        assertEquals(BackupState.entries.toSet(), expectedBackup.keys)
        var legalPairs = 0
        for (from in BackupState.entries) {
            for (to in BackupState.entries) {
                val expected = to in expectedBackup.getValue(from)
                val label = "backup $from -> $to"
                assertEquals(label, expected, LegalTransitions.backupAllows(from, to))

                val result = BackupReducer.reduce(from, BackupEvent(to))
                assertEquals(label, expected, result.isAllowed)
                if (expected) {
                    assertEquals(label, Allowed(to), result)
                    legalPairs++
                } else {
                    assertEquals(label, Illegal(from, to), result)
                }
            }
        }
        assertEquals(48, legalPairs)
    }

    @Test
    fun restoreMatrixMatchesPrdTable() {
        assertEquals(RestoreState.entries.toSet(), expectedRestore.keys)
        var legalPairs = 0
        for (from in RestoreState.entries) {
            for (to in RestoreState.entries) {
                val expected = to in expectedRestore.getValue(from)
                val label = "restore $from -> $to"
                assertEquals(label, expected, LegalTransitions.restoreAllows(from, to))

                val result = RestoreReducer.reduce(from, RestoreEvent(to))
                assertEquals(label, expected, result.isAllowed)
                if (expected) {
                    assertEquals(label, Allowed(to), result)
                    legalPairs++
                } else {
                    assertEquals(label, Illegal(from, to), result)
                }
            }
        }
        assertEquals(21, legalPairs)
    }

    @Test
    fun noStateTransitionIsALegalSelfLoop() {
        for (state in BackupState.entries) {
            assertTrue("$state -> $state", BackupReducer.reduce(state, BackupEvent(state)) !is Allowed)
        }
        for (state in RestoreState.entries) {
            assertTrue("$state -> $state", RestoreReducer.reduce(state, RestoreEvent(state)) !is Allowed)
        }
    }

    @Test
    fun commitPathGoesThroughCommittingState() {
        assertEquals(
            Allowed(BackupState.COMMITTING),
            BackupReducer.reduce(BackupState.UPLOADING, BackupEvent(BackupState.COMMITTING)),
        )
        assertEquals(
            Allowed(BackupState.BACKED_UP),
            BackupReducer.reduce(BackupState.COMMITTING, BackupEvent(BackupState.BACKED_UP)),
        )
        assertTrue(BackupReducer.reduce(BackupState.UPLOADING, BackupEvent(BackupState.BACKED_UP)) is Illegal)
    }

    @Test
    fun restoreHappyPathFollowsPrdChain() {
        val chain = listOf(
            RestoreState.DOWNLOADING,
            RestoreState.VERIFYING_HASH,
            RestoreState.RESOLVING_CONFLICT,
            RestoreState.INSERTING,
            RestoreState.COMPLETED,
        )
        var state = RestoreState.PENDING
        for (next in chain) {
            val result = RestoreReducer.reduce(state, RestoreEvent(next))
            assertEquals(Allowed(next), result)
            state = next
        }
        assertEquals(RestoreState.COMPLETED, state)
    }

    @Test
    fun restoreRetryReentersPendingAndTerminalStatesHaveNoExits() {
        assertEquals(Allowed(RestoreState.PENDING), RestoreReducer.reduce(RestoreState.FAILED_RETRYABLE, RestoreEvent(RestoreState.PENDING)))
        for (terminal in listOf(RestoreState.COMPLETED, RestoreState.FAILED_PERMANENT, RestoreState.CANCELLED)) {
            for (to in RestoreState.entries) {
                assertTrue("$terminal -> $to", RestoreReducer.reduce(terminal, RestoreEvent(to)) is Illegal)
            }
        }
    }
}
