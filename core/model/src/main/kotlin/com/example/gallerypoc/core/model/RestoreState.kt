package com.example.gallerypoc.core.model

/**
 * Restore job states. Legal transitions live in the reducer and are defined by PRD §7.2.
 */
enum class RestoreState {
    PENDING,
    DOWNLOADING,
    VERIFYING_HASH,
    RESOLVING_CONFLICT,
    INSERTING,
    COMPLETED,
    FAILED_RETRYABLE,
    FAILED_PERMANENT,
    CANCELLED,
}
