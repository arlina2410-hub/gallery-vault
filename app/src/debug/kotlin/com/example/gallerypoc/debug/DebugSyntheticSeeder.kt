package com.example.gallerypoc.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.room.withTransaction
import com.example.gallerypoc.GalleryVaultApp
import com.example.gallerypoc.core.database.GalleryDatabase
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class SyntheticSeedResult(
    val inserted: Int,
    val removed: Int,
    val syntheticRows: Long,
    val totalRows: Long,
)

/**
 * Debug-only seeder for the P8 performance dataset. Every write is scoped to
 * [SyntheticMediaFactory.VOLUME_NAME]; real MediaStore rows are never read, updated or deleted.
 */
class DebugSyntheticSeeder(
    private val database: GalleryDatabase,
    private val clock: Clock = SystemClock,
) {
    private val dao = database.localMediaDao()

    suspend fun seed(count: Int = SyntheticMediaFactory.DEFAULT_COUNT): SyntheticSeedResult {
        require(count in 1..MAX_ROW_COUNT) { "count must be between 1 and $MAX_ROW_COUNT" }
        return withContext(Dispatchers.IO) {
            val volume = SyntheticMediaFactory.VOLUME_NAME
            val nowMs = clock.nowMs()
            database.withTransaction {
                val removed = dao.deleteByVolume(volume)
                var start = 0
                while (start < count) {
                    val end = minOf(start + INSERT_CHUNK, count)
                    val batch = ArrayList<com.example.gallerypoc.core.database.entity.LocalMediaEntity>(
                        end - start,
                    )
                    for (index in start until end) {
                        batch += SyntheticMediaFactory.entity(index = index, nowMs = nowMs, total = count)
                    }
                    dao.insertAll(batch)
                    start = end
                }
                SyntheticSeedResult(
                    inserted = count,
                    removed = removed,
                    syntheticRows = dao.countByVolume(volume),
                    totalRows = dao.count(),
                )
            }
        }
    }

    suspend fun clear(): SyntheticSeedResult = withContext(Dispatchers.IO) {
        val volume = SyntheticMediaFactory.VOLUME_NAME
        database.withTransaction {
            val removed = dao.deleteByVolume(volume)
            SyntheticSeedResult(
                inserted = 0,
                removed = removed,
                syntheticRows = dao.countByVolume(volume),
                totalRows = dao.count(),
            )
        }
    }

    suspend fun status(): SyntheticSeedResult = withContext(Dispatchers.IO) {
        SyntheticSeedResult(
            inserted = 0,
            removed = 0,
            syntheticRows = dao.countByVolume(SyntheticMediaFactory.VOLUME_NAME),
            totalRows = dao.count(),
        )
    }

    private companion object {
        const val INSERT_CHUNK = 500
        const val MAX_ROW_COUNT = 200_000
    }
}

/** Writes sanitized synthetic-seed counts to `files/debug/synthetic-seed.json` for adb checks. */
object DebugSyntheticStatus {
    const val RELATIVE_PATH: String = "debug/synthetic-seed.json"

    suspend fun write(
        app: GalleryVaultApp,
        action: String,
        requestedCount: Int,
        seeder: DebugSyntheticSeeder = DebugSyntheticSeeder(app.database, SystemClock),
    ): File {
        val result = seeder.status()
        val root = JSONObject()
            .put("ok", true)
            .put("action", action)
            .put("volume_name", SyntheticMediaFactory.VOLUME_NAME)
            .put("requested_count", requestedCount)
            .put("synthetic_rows", result.syntheticRows)
            .put("total_rows", result.totalRows)
            .put("generated_at_ms", SystemClock.nowMs())
        val file = File(app.filesDir, RELATIVE_PATH)
        file.parentFile?.mkdirs()
        val staging = File(file.parentFile, "${file.name}.tmp")
        staging.writeText(root.toString(2))
        if (!staging.renameTo(file)) {
            file.writeText(staging.readText())
            staging.delete()
        }
        return file
    }
}

/**
 * Debug-only receiver for seeding/clearing synthetic media over adb:
 * `adb shell am broadcast -a com.example.gallerypoc.DEBUG_SEED_SYNTHETIC --ei count 50000`
 * `adb shell am broadcast -a com.example.gallerypoc.DEBUG_CLEAR_SYNTHETIC`
 */
class DebugSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? GalleryVaultApp ?: return
        val clear = intent.action == ACTION_CLEAR
        val count = if (clear) {
            0
        } else {
            intent.getIntExtra(EXTRA_COUNT, SyntheticMediaFactory.DEFAULT_COUNT)
                .takeIf { it > 0 } ?: SyntheticMediaFactory.DEFAULT_COUNT
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val seeder = DebugSyntheticSeeder(app.database, SystemClock)
                if (clear) seeder.clear() else seeder.seed(count)
                DebugSyntheticStatus.write(
                    app = app,
                    action = if (clear) "clear" else "seed",
                    requestedCount = count,
                    seeder = seeder,
                )
            } catch (_: Throwable) {
                // Never log media details; a missing status file marks the failure for adb.
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SEED: String = "com.example.gallerypoc.DEBUG_SEED_SYNTHETIC"
        const val ACTION_CLEAR: String = "com.example.gallerypoc.DEBUG_CLEAR_SYNTHETIC"
        const val EXTRA_COUNT: String = "count"
    }
}
