package com.example.gallerypoc.feature.gallery.selection

import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.MediaType

/** Android intent/delete-request helpers for Library multi-select actions. */
object SelectionActions {
    fun uriOf(entity: LocalMediaEntity): Uri = Uri.parse(entity.contentUri)

    fun mimeTypeFor(entities: List<LocalMediaEntity>): String {
        val types = entities.map { entity ->
            entity.mimeType.ifBlank {
                if (entity.mediaType == MediaType.VIDEO) "video/*" else "image/*"
            }
        }.distinct()
        return when {
            types.size == 1 -> types[0]
            types.all { it.startsWith("image/") } -> "image/*"
            types.all { it.startsWith("video/") } -> "video/*"
            else -> "*/*"
        }
    }

    fun shareIntent(
        entities: List<LocalMediaEntity>,
        chooserTitle: String,
    ): Intent {
        require(entities.isNotEmpty()) { "share requires at least one item" }
        val uris = entities.map(::uriOf)
        val mimeType = mimeTypeFor(entities)
        val clip = ClipData.newRawUri("", uris.first())
        for (uri in uris.drop(1)) clip.addItem(ClipData.Item(uri))
        val target = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        target.clipData = clip
        target.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(target, chooserTitle)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun createDeleteRequest(
        context: Context,
        uris: List<Uri>,
    ): PendingIntent = MediaStore.createDeleteRequest(context.contentResolver, uris)

    /** Splits a large selection into system delete requests that each stay small. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun createDeleteRequests(
        context: Context,
        entities: List<LocalMediaEntity>,
    ): List<PendingIntent> = SelectionPolicy.chunks(entities.map(::uriOf))
        .map { chunk -> createDeleteRequest(context, chunk) }
}
