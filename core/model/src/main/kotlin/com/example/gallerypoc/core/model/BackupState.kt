package com.example.gallerypoc.core.model

/**
 * Backup record states. Legal transitions live in the reducer and are defined by PRD §7.1.
 */
enum class BackupState {
    QUEUED,
    STAGING,
    UPLOADING,
    COMMITTING,
    RECONCILIATION_REQUIRED,
    BACKED_UP,
    INTEGRITY_VERIFIED,
    RATE_LIMITED,
    FAILED_RETRYABLE,
    NEEDS_ATTENTION,
    UNSUPPORTED_TOO_LARGE,
    LOCAL_SOURCE_MISSING,
    PAUSED_CONSTRAINTS,
    PAUSED_USER,
    AUTH_REQUIRED,
    REMOTE_ACCESS_LOST,
    REMOTE_MISSING,
}
