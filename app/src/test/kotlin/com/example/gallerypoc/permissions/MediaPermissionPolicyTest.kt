package com.example.gallerypoc.permissions

import android.Manifest
import com.example.gallerypoc.core.media.MediaAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPermissionPolicyTest {
    @Test
    fun requiredPermissionsFollowApiLevel() {
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            MediaPermissionPolicy.requiredPermissions(29),
        )
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            MediaPermissionPolicy.requiredPermissions(32),
        )
        assertEquals(
            listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            ),
            MediaPermissionPolicy.requiredPermissions(33),
        )
        assertEquals(
            listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            MediaPermissionPolicy.requiredPermissions(34),
        )
        assertEquals(
            MediaPermissionPolicy.requiredPermissions(34),
            MediaPermissionPolicy.requiredPermissions(36),
        )
    }

    @Test
    fun permanentDenialNeedsNoAccessNoRationaleAndAPriorRequest() {
        assertTrue(
            MediaPermissionPolicy.isPermanentlyDenied(
                access = MediaAccess.NONE,
                hasRequested = true,
                shouldShowRationale = false,
            ),
        )
        assertFalse(
            MediaPermissionPolicy.isPermanentlyDenied(
                access = MediaAccess.NONE,
                hasRequested = false,
                shouldShowRationale = false,
            ),
        )
        assertFalse(
            MediaPermissionPolicy.isPermanentlyDenied(
                access = MediaAccess.NONE,
                hasRequested = true,
                shouldShowRationale = true,
            ),
        )
        assertFalse(
            MediaPermissionPolicy.isPermanentlyDenied(
                access = MediaAccess.PARTIAL,
                hasRequested = true,
                shouldShowRationale = false,
            ),
        )
        assertFalse(
            MediaPermissionPolicy.isPermanentlyDenied(
                access = MediaAccess.FULL,
                hasRequested = true,
                shouldShowRationale = false,
            ),
        )
    }
}
