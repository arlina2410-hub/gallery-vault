package com.example.gallerypoc

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Process
import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.recovery.RecoveryReport
import com.example.gallerypoc.core.backup.recovery.StartupRecovery
import com.example.gallerypoc.core.backup.restore.AppPrivateRestoreSink
import com.example.gallerypoc.core.backup.restore.RestoreEngine
import com.example.gallerypoc.core.backup.upload.UploadEngine
import com.example.gallerypoc.core.media.AndroidMediaAccessProvider
import com.example.gallerypoc.core.media.AndroidMediaStoreSource
import com.example.gallerypoc.core.media.MediaIndexCoordinator
import com.example.gallerypoc.core.media.MediaIndexer
import com.example.gallerypoc.core.media.MediaUploadStager
import com.example.gallerypoc.core.database.BackupTransactions
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.database.MediaIndexTransactions
import com.example.gallerypoc.core.database.RestoreTransactions
import com.example.gallerypoc.core.database.RoomBackupTargetRegistrar
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.feature.gallery.thumbnails.installGalleryImageLoader
import com.example.gallerypoc.provider.telegram.TdClientConfig
import com.example.gallerypoc.provider.telegram.TdClientHost
import com.example.gallerypoc.provider.telegram.TelegramBackupStorageProvider
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Application-scoped singletons: one Room database and one TDLib client (PRD §4.5). */
@HiltAndroidApp
class GalleryVaultApp : Application() {
    lateinit var database: GalleryDatabase
        private set

    lateinit var telegramHost: TdClientHost
        private set

    lateinit var backupTransactions: BackupTransactions
        private set

    lateinit var backupProvider: TelegramBackupStorageProvider
        private set

    lateinit var restoreEngine: RestoreEngine
        private set

    lateinit var uploadEngine: UploadEngine
        private set

    lateinit var mediaIndexer: MediaIndexer
        private set

    lateinit var mediaIndexCoordinator: MediaIndexCoordinator
        private set

    lateinit var mediaAccessProvider: AndroidMediaAccessProvider
        private set

    /** Debug builds honour fault specs; release builds compile the no-op. */
    val faultInjector: FaultInjector = FaultInjector()

    /** PRD §7.1 upload staging; `/p0-07`'s `MediaUploadStager` uses the same directory. */
    val uploadStagingDir: File by lazy { File(filesDir, UPLOAD_STAGING_DIR) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recoveryMutex = Mutex()
    private val lowRamDevice: Boolean
        get() = (getSystemService(ActivityManager::class.java))?.isLowRamDevice == true

    override fun onCreate() {
        super.onCreate()
        installVariantStrictMode()
        installGalleryImageLoader(this)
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
        backupTransactions = BackupTransactions(database, SystemClock)
        mediaAccessProvider = AndroidMediaAccessProvider(this)
        mediaIndexer = MediaIndexer(
            transactions = MediaIndexTransactions(database, SystemClock),
            source = AndroidMediaStoreSource(this),
            accessProvider = mediaAccessProvider,
        )
        mediaIndexCoordinator = MediaIndexCoordinator(
            context = this,
            indexer = mediaIndexer,
            scope = appScope,
        )
        mediaIndexCoordinator.start()
        backupProvider = telegramHost.backupProvider
        uploadEngine = UploadEngine(
            database = database,
            transactions = backupTransactions,
            provider = backupProvider,
            stager = MediaUploadStager(
                context = this,
                database = database,
                stagingDir = uploadStagingDir,
                thumbnailDir = File(cacheDir, THUMBNAIL_DIR),
            ),
            clock = SystemClock,
            faults = faultInjector,
            scope = appScope,
            maxConcurrency = if (lowRamDevice) 1 else 2,
        )
        restoreEngine = RestoreEngine(
            database = database,
            transactions = RestoreTransactions(database, SystemClock),
            provider = backupProvider,
            sink = AppPrivateRestoreSink(File(filesDir, RESTORED_DIR)),
            stagingDir = File(cacheDir, RESTORE_STAGING_DIR),
            injector = faultInjector,
        )
        // PRD §8.6: reconciliation runs once the session is ready, before the queue may retry.
        appScope.launch {
            telegramHost.account.filterNotNull().first()
            if (runCatching { runStartupRecovery() }.isSuccess) uploadEngine.start()
        }
    }

    /**
     * PRD §8.6 startup pass. Safe to call more than once: attempts already reconciled are skipped,
     * and the debug dump reuses it so a script can count remote duplicates after a kill.
     */
    suspend fun runStartupRecovery(): RecoveryReport? = recoveryMutex.withLock {
        if (telegramHost.account.value == null) return@withLock null
        StartupRecovery(
            transactions = backupTransactions,
            source = telegramHost.reconciliationSource(),
            stagingDir = uploadStagingDir,
        ).run()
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

    /** T0-7(a): clears only Room. TDLib, the session and app-private files stay (PRD §8.5). */
    suspend fun wipeRoomOnly() = withContext(Dispatchers.IO) {
        database.clearAllTables()
        telegramHost.refreshAuthorizedAccount()
    }

    /**
     * T0-7(b): app data is gone, so the TDLib session and DB key must be recreated by a login.
     * The process is killed because one process may own only one TDLib client (PRD §4.5).
     */
    suspend fun wipeEverything() = withContext(Dispatchers.IO) {
        database.close()
        deleteDatabase(GalleryDatabase.FILE_NAME)
        filesDir.deleteRecursively()
        cacheDir.deleteRecursively()
        getSharedPreferences(HARNESS_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        Process.killProcess(Process.myPid())
    }

    private companion object {
        const val HARNESS_PREFS = "harness"
        const val KEY_TEST_DC = "use_test_dc"
        const val KEY_PREFS = "gv_tdlib_key"
        const val RESTORED_DIR = "restored"
        const val RESTORE_STAGING_DIR = "restore-staging"
        const val UPLOAD_STAGING_DIR = "staging"
        const val THUMBNAIL_DIR = "thumbnails"
    }
}
