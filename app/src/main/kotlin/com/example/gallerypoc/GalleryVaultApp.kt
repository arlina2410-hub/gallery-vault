package com.example.gallerypoc

import android.app.Application
import android.content.Context
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.RoomBackupTargetRegistrar
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.provider.telegram.TdClientConfig
import com.example.gallerypoc.provider.telegram.TdClientHost
import dagger.hilt.android.HiltAndroidApp

/** Application-scoped singletons: one Room database and one TDLib client (PRD §4.5). */
@HiltAndroidApp
class GalleryVaultApp : Application() {
    lateinit var database: GalleryDatabase
        private set

    lateinit var telegramHost: TdClientHost
        private set

    override fun onCreate() {
        super.onCreate()
        database = GalleryDatabase.open(this)
        val prefs = getSharedPreferences(HARNESS_PREFS, Context.MODE_PRIVATE)
        val testDc = BuildConfig.DEBUG && prefs.getBoolean(KEY_TEST_DC, false)
        telegramHost = TdClientHost(
            context = this,
            config = TdClientConfig(
                apiId = BuildConfig.TG_API_ID,
                apiHash = BuildConfig.TG_API_HASH,
                useTestDc = testDc,
                applicationVersion = BuildConfig.VERSION_NAME,
            ),
            targetRegistrar = RoomBackupTargetRegistrar(database, SystemClock),
        )
    }

    fun isTestDcEnabled(): Boolean =
        BuildConfig.DEBUG && getSharedPreferences(HARNESS_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_TEST_DC, false)

    /** Debug harness only; takes effect on the next start because one process owns one client. */
    fun setTestDcEnabled(enabled: Boolean) {
        if (!BuildConfig.DEBUG) return
        getSharedPreferences(HARNESS_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TEST_DC, enabled)
            .apply()
    }

    private companion object {
        const val HARNESS_PREFS = "harness"
        const val KEY_TEST_DC = "use_test_dc"
    }
}
