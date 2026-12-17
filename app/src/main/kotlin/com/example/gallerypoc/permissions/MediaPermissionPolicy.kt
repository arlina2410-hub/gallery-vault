package com.example.gallerypoc.permissions

import android.Manifest
import android.os.Build
import com.example.gallerypoc.core.media.MediaAccess

/** Pure permission rules for every supported API level, unit-tested on the JVM. */
object MediaPermissionPolicy {
    fun requiredPermissions(sdkInt: Int): List<String> = when {
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )

        sdkInt >= Build.VERSION_CODES.TIRAMISU -> listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )

        else -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /**
     * Android returns false from `shouldShowRequestPermissionRationale` both before the first
     * request and after a permanent denial, so the persisted "has requested" flag separates them.
     */
    fun isPermanentlyDenied(
        access: MediaAccess,
        hasRequested: Boolean,
        shouldShowRationale: Boolean,
    ): Boolean = access == MediaAccess.NONE && hasRequested && !shouldShowRationale
}
