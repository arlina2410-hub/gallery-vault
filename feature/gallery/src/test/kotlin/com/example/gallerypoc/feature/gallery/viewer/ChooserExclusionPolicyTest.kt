package com.example.gallerypoc.feature.gallery.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class ChooserExclusionPolicyTest {
    @Test
    fun excludesAllOwnActivitiesAndKeepsThirdPartyHandlers() {
        val handlers = listOf(
            "com.example.gallerypoc" to "com.example.gallerypoc.MainActivity",
            "com.other.app" to "com.other.app.ViewActivity",
            "com.example.gallerypoc" to "com.example.gallerypoc.debug.DebugHarnessActivity",
            "com.example.gallerypoc" to "com.example.gallerypoc.MainActivity",
        )
        assertEquals(
            listOf(
                "com.example.gallerypoc.MainActivity",
                "com.example.gallerypoc.debug.DebugHarnessActivity",
            ),
            ChooserExclusionPolicy.ownActivityClasses(
                ownPackage = "com.example.gallerypoc",
                handlers = handlers,
            ),
        )
    }

    @Test
    fun returnsEmptyWhenOnlyOtherAppsHandleTheIntent() {
        val handlers = listOf("com.other.app" to "com.other.app.ViewActivity")
        assertEquals(
            emptyList<String>(),
            ChooserExclusionPolicy.ownActivityClasses(
                ownPackage = "com.example.gallerypoc",
                handlers = handlers,
            ),
        )
    }
}
