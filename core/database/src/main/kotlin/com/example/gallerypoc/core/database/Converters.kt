package com.example.gallerypoc.core.database

import androidx.room.TypeConverter
import com.example.gallerypoc.core.model.AttemptOutcome
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.ConflictPolicy
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.EncryptionMode
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.PauseReason
import com.example.gallerypoc.core.model.RestoreState
import com.example.gallerypoc.core.model.SourceStatus
import com.example.gallerypoc.core.model.TargetStatus

/** Every enum column is stored as its stable [Enum.name] TEXT value (PRD §6). */
class Converters {
    @TypeConverter
    fun backupStateToString(value: BackupState): String = value.name

    @TypeConverter
    fun stringToBackupState(value: String): BackupState = BackupState.valueOf(value)

    @TypeConverter
    fun restoreStateToString(value: RestoreState): String = value.name

    @TypeConverter
    fun stringToRestoreState(value: String): RestoreState = RestoreState.valueOf(value)

    @TypeConverter
    fun pauseReasonToString(value: PauseReason): String = value.name

    @TypeConverter
    fun stringToPauseReason(value: String): PauseReason = PauseReason.valueOf(value)

    @TypeConverter
    fun sourceStatusToString(value: SourceStatus): String = value.name

    @TypeConverter
    fun stringToSourceStatus(value: String): SourceStatus = SourceStatus.valueOf(value)

    @TypeConverter
    fun hashStatusToString(value: HashStatus): String = value.name

    @TypeConverter
    fun stringToHashStatus(value: String): HashStatus = HashStatus.valueOf(value)

    @TypeConverter
    fun backupIntentToString(value: BackupIntent): String = value.name

    @TypeConverter
    fun stringToBackupIntent(value: String): BackupIntent = BackupIntent.valueOf(value)

    @TypeConverter
    fun mediaTypeToString(value: MediaType): String = value.name

    @TypeConverter
    fun stringToMediaType(value: String): MediaType = MediaType.valueOf(value)

    @TypeConverter
    fun targetStatusToString(value: TargetStatus): String = value.name

    @TypeConverter
    fun stringToTargetStatus(value: String): TargetStatus = TargetStatus.valueOf(value)

    @TypeConverter
    fun destinationTypeToString(value: DestinationType): String = value.name

    @TypeConverter
    fun stringToDestinationType(value: String): DestinationType = DestinationType.valueOf(value)

    @TypeConverter
    fun encryptionModeToString(value: EncryptionMode): String = value.name

    @TypeConverter
    fun stringToEncryptionMode(value: String): EncryptionMode = EncryptionMode.valueOf(value)

    @TypeConverter
    fun attemptOutcomeToString(value: AttemptOutcome): String = value.name

    @TypeConverter
    fun stringToAttemptOutcome(value: String): AttemptOutcome = AttemptOutcome.valueOf(value)

    @TypeConverter
    fun conflictPolicyToString(value: ConflictPolicy): String = value.name

    @TypeConverter
    fun stringToConflictPolicy(value: String): ConflictPolicy = ConflictPolicy.valueOf(value)
}
