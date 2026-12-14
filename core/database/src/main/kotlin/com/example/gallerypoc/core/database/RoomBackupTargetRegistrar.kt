package com.example.gallerypoc.core.database

import androidx.room.withTransaction
import com.example.gallerypoc.core.database.entity.BackupTargetEntity
import com.example.gallerypoc.core.model.BackupTargetRegistrar
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.EncryptionMode
import com.example.gallerypoc.core.model.TargetStatus
import java.util.UUID

/**
 * The only writer of `backup_targets` rows created by authorization (PRD §4.2, §6.3).
 * Account switch keeps old records untouched; only the old target's status changes (G12).
 */
class RoomBackupTargetRegistrar(
    private val database: GalleryDatabase,
    clock: Clock,
) : BackupTargetRegistrar {
    private val targets = database.backupTargetDao()
    private val transactions = BackupTransactions(database, clock)

    override suspend fun activateTarget(
        providerType: String,
        accountIdentifier: String,
        destinationType: DestinationType,
        destinationChatId: String,
    ) {
        targets.listActive(providerType)
            .filter { it.accountIdentifier != accountIdentifier }
            .forEach { transactions.deactivateTarget(it.targetId, TargetStatus.INACTIVE_ACCOUNT_CHANGED) }

        database.withTransaction {
            val existing = targets.findByAccount(providerType, accountIdentifier, destinationType)
            if (existing == null) {
                targets.insert(
                    BackupTargetEntity(
                        targetId = UUID.randomUUID().toString(),
                        providerType = providerType,
                        accountIdentifier = accountIdentifier,
                        destinationType = destinationType,
                        destinationChatId = destinationChatId,
                        isActive = true,
                        status = TargetStatus.ACTIVE,
                        encryptionMode = EncryptionMode.NONE_DISCLOSED,
                    ),
                )
            } else {
                targets.activate(existing.targetId, destinationChatId, TargetStatus.ACTIVE)
                transactions.requeueAuthRequired(existing.targetId)
            }
        }
    }
}
