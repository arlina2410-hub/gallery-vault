package com.example.gallerypoc.core.model

/** Why a backup record is paused; stored in `backup_records.pause_reason`. PRD §6.4. */
enum class PauseReason {
    WIFI,
    CHARGING,
    LOW_STORAGE,
    NO_NETWORK,
    BATTERY_SAVER,
}

/** Presence of the local original behind a record. PRD §6.1. */
enum class SourceStatus {
    PRESENT,
    MODIFIED,
    MISSING,
    NOT_VISIBLE,
}

/** State of the local SHA-256 hash pass. PRD §6.1. */
enum class HashStatus {
    NONE,
    PENDING,
    DONE,
    FAILED,
}

/** Whether a local item should be backed up. PRD §6.1. */
enum class BackupIntent {
    DEFAULT,
    WANT,
    EXCLUDED,
}

/** Health of a backup destination. PRD §6.3, §7.1. */
enum class TargetStatus {
    ACTIVE,
    INACTIVE_ACCOUNT_CHANGED,
    ACCESS_LOST,
}

/** Immutable outcome of one upload attempt. PRD §6.5. */
enum class AttemptOutcome {
    IN_FLIGHT,
    SUCCEEDED,
    FAILED,
    RECONCILED_REMOTE,
    ORPHANED,
    CANCELLED,
}

/** Where a backup target writes. PRD §6.3. */
enum class DestinationType {
    SAVED_MESSAGES,
    PRIVATE_CHANNEL,
}

/** Local media kind. PRD §6.1. */
enum class MediaType {
    PHOTO,
    VIDEO,
}

/** Encryption mode of one backup target. PRD §6.3, §9.3 (D-05). */
enum class EncryptionMode {
    NONE_DISCLOSED,
    APP_AEAD_V1,
}

/** Restore name-collision policy. PRD §6.6, §7.2. */
enum class ConflictPolicy {
    AUTO_RENAME,
    ASK,
    SKIP,
}
