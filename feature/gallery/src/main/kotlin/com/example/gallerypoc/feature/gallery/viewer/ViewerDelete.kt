package com.example.gallerypoc.feature.gallery.viewer

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of a direct `ContentResolver.delete` attempt on API 29. */
sealed interface DirectDeleteOutcome {
    data object Deleted : DirectDeleteOutcome
    data class NeedsConsent(val intentSender: IntentSender) : DirectDeleteOutcome
    data object Failed : DirectDeleteOutcome
}

/**
 * Delete helpers for P5. API 30+ uses `MediaStore.createDeleteRequest` (one system dialog, no
 * second in-app confirmation); API 29 confirms in-app and then handles the recoverable security
 * consent before retrying the delete. No extra storage permission is requested.
 */
object ViewerDelete {
    fun systemDeleteRequest(context: Context, uri: Uri): PendingIntent =
        MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))

    suspend fun deleteDirectOrConsent(
        resolver: ContentResolver,
        uri: Uri,
    ): DirectDeleteOutcome = withContext(Dispatchers.IO) {
        try {
            val deleted = resolver.delete(uri, null, null)
            if (deleted > 0) DirectDeleteOutcome.Deleted else DirectDeleteOutcome.Failed
        } catch (recoverable: RecoverableSecurityException) {
            DirectDeleteOutcome.NeedsConsent(recoverable.userAction.actionIntent.intentSender)
        } catch (_: SecurityException) {
            DirectDeleteOutcome.Failed
        }
    }
}
