package com.example.gallerypoc.provider.fake

import com.example.gallerypoc.core.backup.contract.ProviderContractTest
import com.example.gallerypoc.core.backup.provider.BackupStorageProvider

/** The fake is the reference implementation of the provider contract (PRD §4.4). */
class FakeProviderContractTest : ProviderContractTest() {
    override fun createProvider(): BackupStorageProvider = FakeBackupProvider()
}
