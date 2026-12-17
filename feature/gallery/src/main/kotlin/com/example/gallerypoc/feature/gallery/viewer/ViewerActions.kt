package com.example.gallerypoc.feature.gallery.viewer

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Pure filter deciding which chooser handlers belong to this app and must be excluded. */
internal object ChooserExclusionPolicy {
    fun ownActivityClasses(
        ownPackage: String,
        handlers: List<Pair<String, String>>,
    ): List<String> = handlers
        .filter { (packageName, _) -> packageName == ownPackage }
        .map { (_, className) -> className }
        .distinct()
}

/** Standard Android intents for the viewer actions; media always stays on-device. */
object ViewerActions {
    fun shareIntent(uri: Uri, mimeType: String): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    fun editIntent(uri: Uri, mimeType: String): Intent =
        Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(uri, mimeType)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }

    fun useAsIntent(uri: Uri, mimeType: String): Intent =
        Intent(Intent.ACTION_ATTACH_DATA).apply {
            setDataAndType(uri, mimeType)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    fun viewIntent(uri: Uri, mimeType: String): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    fun chooser(context: Context, target: Intent, title: String): Intent {
        val handlers = context.packageManager.queryIntentActivities(
            target,
            PackageManager.MATCH_DEFAULT_ONLY,
        ).map { info -> info.activityInfo.packageName to info.activityInfo.name }
        val ownClasses = ChooserExclusionPolicy.ownActivityClasses(
            ownPackage = context.packageName,
            handlers = handlers,
        )
        return Intent.createChooser(target, title).apply {
            if (ownClasses.isNotEmpty()) {
                val excluded = ownClasses
                    .map { className -> ComponentName(context.packageName, className) }
                    .toTypedArray()
                putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excluded)
            }
        }
    }

    /** Starts an external activity without crashing when no handler exists. */
    fun launch(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent) }.isSuccess
}
