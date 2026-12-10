package com.example.gallerypoc.provider.telegram

import android.content.Context
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.security.KeyStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Real Keystore coverage for PRD §8.1/§9.2 and T0-2's "DB key is Keystore-wrapped" clause. */
@RunWith(AndroidJUnit4::class)
class TdDatabaseKeyStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun keyIsStableAcrossLoadsAndNeverStoredInPlaintext() {
        reset()

        val first = TdDatabaseKeyStore(context).loadOrCreate()
        val second = TdDatabaseKeyStore(context).loadOrCreate()

        assertEquals(32, first.size)
        assertArrayEquals(first, second)
        val stored = context.getSharedPreferences(
            TdDatabaseKeyStore.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(TdDatabaseKeyStore.KEY_WRAPPED, null)
        assertFalse(stored.isNullOrBlank())
        assertNotEquals(Base64.encodeToString(first, Base64.NO_WRAP), stored)
    }

    @Test
    fun wrappedKeyCannotBeDecryptedAfterTheKeystoreKeyIsDeleted() {
        reset()
        TdDatabaseKeyStore(context).loadOrCreate()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .deleteEntry(TdDatabaseKeyStore.KEY_ALIAS)

        val failure = runCatching { TdDatabaseKeyStore(context).loadOrCreate() }

        assertEquals(true, failure.isFailure)
    }

    private fun reset() {
        context.getSharedPreferences(TdDatabaseKeyStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .deleteEntry(TdDatabaseKeyStore.KEY_ALIAS)
    }
}
