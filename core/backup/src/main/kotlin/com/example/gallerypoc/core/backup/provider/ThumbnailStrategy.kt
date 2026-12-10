package com.example.gallerypoc.core.backup.provider

import java.io.File

/**
 * Decides how remote thumbnails are produced (PRD §4.3). Reading them stays behind
 * [BackupStorageProvider.downloadThumbnail]; Option B may need a sidecar-pack strategy.
 */
interface ThumbnailStrategy {
    /** Writes the thumbnail for [source] to [dest]. Returns false when no thumbnail is produced. */
    suspend fun produce(source: File, dest: File): Boolean
}
