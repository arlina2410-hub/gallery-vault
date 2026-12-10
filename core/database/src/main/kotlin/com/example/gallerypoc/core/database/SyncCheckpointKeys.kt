package com.example.gallerypoc.core.database

/** The checkpoint keys named by PRD §6.7. */
object SyncCheckpointKeys {
    const val MEDIA_VERSION = "media.version"

    fun mediaGeneration(volumeName: String): String = "media.generation.$volumeName"

    fun remoteIndexCursor(targetId: String): String = "remote.index.cursor.$targetId"
}
