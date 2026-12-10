package com.example.gallerypoc.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.EncryptionMode
import com.example.gallerypoc.core.model.TargetStatus

/** A backup destination. PRD §6.3. */
@Entity(
    tableName = "backup_targets",
    indices = [
        Index(
            value = ["provider_type", "account_identifier", "destination_type", "destination_chat_id"],
            unique = true,
        ),
    ],
)
data class BackupTargetEntity(
    @PrimaryKey @ColumnInfo(name = "target_id") val targetId: String,
    @ColumnInfo(name = "provider_type") val providerType: String,
    @ColumnInfo(name = "account_identifier") val accountIdentifier: String,
    @ColumnInfo(name = "destination_type") val destinationType: DestinationType,
    @ColumnInfo(name = "destination_chat_id") val destinationChatId: String? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    @ColumnInfo(name = "status") val status: TargetStatus,
    @ColumnInfo(name = "encryption_mode") val encryptionMode: EncryptionMode,
)
