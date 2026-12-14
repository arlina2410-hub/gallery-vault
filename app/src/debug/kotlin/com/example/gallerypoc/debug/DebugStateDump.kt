package com.example.gallerypoc.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.gallerypoc.GalleryVaultApp
import com.example.gallerypoc.core.model.BackupState
import com.example.gallerypoc.core.model.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Debug-only state dump for `tools/kill-loop.sh` (PRD §13 T0-4/T0-5). Runs startup recovery
 * first, then writes queue state and per-SHA remote counts to `files/debug/state-dump.json`,
 * which `adb shell run-as com.example.gallerypoc cat ...` can read without root.
 */
object DebugStateDump {
    const val ACTION = "com.example.gallerypoc.DEBUG_DUMP_STATE"
    const val RELATIVE_PATH = "debug/state-dump.json"

    suspend fun write(app: GalleryVaultApp): File {
        val recovery = runCatching { app.runStartupRecovery() }.getOrNull()
        val records = app.database.backupRecordDao().listAll()
        val counts = runCatching { app.telegramHost.countRemoteMessagesBySha256() }
            .getOrDefault(emptyMap())
        val lost = records
            .filter { it.state != BackupState.BACKED_UP && it.state != BackupState.INTEGRITY_VERIFIED }
            .map { it.recordId }

        val root = JSONObject()
        root.put("generated_at_ms", SystemClock.nowMs())
        root.put("account_ready", app.telegramHost.account.value != null)
        root.put("recovery", recoveryJson(recovery))
        root.put("records", JSONArray().apply {
            records.forEach { record ->
                put(
                    JSONObject()
                        .put("record_id", record.recordId)
                        .put("sha256", record.blobSha256)
                        .put("state", record.state.name)
                        .put("remote_message_id", record.remoteMessageId ?: JSONObject.NULL),
                )
            }
        })
        root.put("remote_counts", JSONObject().apply {
            counts.forEach { (sha, count) -> put(sha, count) }
        })
        root.put("duplicates", JSONObject().apply {
            counts.filterValues { it > 1 }.forEach { (sha, count) -> put(sha, count) }
        })
        root.put("lost_record_ids", JSONArray(lost))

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

    private fun recoveryJson(recovery: com.example.gallerypoc.core.backup.recovery.RecoveryReport?) =
        recovery?.let {
            JSONObject()
                .put("in_flight_attempts", it.inFlightAttempts)
                .put("orphans_deleted", it.orphansDeleted)
                .put("adopted_pending", it.adoptedPending)
                .put("reconciled_remote", it.reconciledRemote)
                .put("requeued", it.requeued)
                .put("failed_unknown", it.failedUnknown)
                .put("pending_deleted", it.pendingDeleted)
        } ?: JSONObject.NULL
}

/** Debug-only receiver; started by `adb shell am broadcast -a com.example.gallerypoc.DEBUG_DUMP_STATE`. */
class DebugDumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? GalleryVaultApp ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                DebugStateDump.write(app)
            } catch (_: Throwable) {
                // The kill loop treats a missing dump as failure; never log record contents here.
            } finally {
                pending.finish()
            }
        }
    }
}
