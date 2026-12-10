package com.example.gallerypoc.core.model

/**
 * Registers the provider destination that became active after a successful authorization
 * (PRD §6.3). Implemented by `:core:database` so providers stay free of Room dependencies.
 */
interface BackupTargetRegistrar {
    /**
     * Creates or reactivates the target for [accountIdentifier]. Any active target of the same
     * provider that belongs to another account is deactivated as [TargetStatus.INACTIVE_ACCOUNT_CHANGED].
     */
    suspend fun activateTarget(
        providerType: String,
        accountIdentifier: String,
        destinationType: DestinationType,
        destinationChatId: String,
    )
}
