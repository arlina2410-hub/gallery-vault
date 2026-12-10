package com.example.gallerypoc.core.model

/**
 * PRD §7.1 (backup) and §7.2 (restore) as data. A state absent from a row has no legal
 * outgoing transition. Never bypass this table: every state change goes through the reducers.
 */
object LegalTransitions {
    val backup: Map<BackupState, Set<BackupState>> = mapOf(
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
        BackupState.NEEDS_ATTENTION to setOf(
            BackupState.QUEUED,
        ),
        BackupState.UNSUPPORTED_TOO_LARGE to setOf(
            BackupState.QUEUED,
        ),
        BackupState.LOCAL_SOURCE_MISSING to setOf(
            BackupState.QUEUED,
        ),
        BackupState.PAUSED_CONSTRAINTS to setOf(
            BackupState.QUEUED,
            BackupState.PAUSED_USER,
        ),
        BackupState.PAUSED_USER to setOf(
            BackupState.QUEUED,
        ),
        BackupState.AUTH_REQUIRED to setOf(
            BackupState.QUEUED,
        ),
        BackupState.REMOTE_ACCESS_LOST to setOf(
            BackupState.QUEUED,
        ),
        BackupState.REMOTE_MISSING to setOf(
            BackupState.QUEUED,
        ),
    )

    val restore: Map<RestoreState, Set<RestoreState>> = mapOf(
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
        RestoreState.FAILED_RETRYABLE to setOf(
            RestoreState.PENDING,
        ),
        RestoreState.COMPLETED to emptySet(),
        RestoreState.FAILED_PERMANENT to emptySet(),
        RestoreState.CANCELLED to emptySet(),
    )

    init {
        check(backup.keys == BackupState.entries.toSet()) { "backup table must cover every state" }
        check(restore.keys == RestoreState.entries.toSet()) { "restore table must cover every state" }
    }

    fun backupAllows(from: BackupState, to: BackupState): Boolean = to in backup.getValue(from)

    fun restoreAllows(from: RestoreState, to: RestoreState): Boolean = to in restore.getValue(from)
}
