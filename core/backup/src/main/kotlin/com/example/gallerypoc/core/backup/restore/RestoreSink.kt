package com.example.gallerypoc.core.backup.restore

import java.io.File
import java.io.IOException

/**
 * Final placement of a verified restore (PRD §7.2). Phase 0 moves the file into an app-private
 * `restored/` directory; Phase 3 plugs in a `MediaStore` sink without touching [RestoreEngine].
 */
interface RestoreSink {
    data class Inserted(
        val contentUri: String,
        val finalDisplayName: String,
    )

    /**
     * [stagedFile] is readable app-private bytes whose SHA-256 already matched the blob. The sink
     * either moves or copies them and must never overwrite an existing item.
     */
    suspend fun insert(
        stagedFile: File,
        displayName: String,
        relativePath: String,
    ): Inserted
}

/**
 * App-private Phase 0 sink. The file is moved to [restoredDir] under a collision-safe name; the
 * returned URI is a `file://` URI so the harness can read it back and re-check the digest.
 */
class AppPrivateRestoreSink(private val restoredDir: File) : RestoreSink {
    override suspend fun insert(
        stagedFile: File,
        displayName: String,
        relativePath: String,
    ): RestoreSink.Inserted {
        if (!restoredDir.isDirectory && !restoredDir.mkdirs()) {
            throw IOException("restored directory unavailable")
        }
        val target = uniqueTarget(safeName(displayName))
        try {
            stagedFile.copyTo(target, overwrite = false)
        } catch (error: IOException) {
            target.delete()
            throw error
        }
        if (!stagedFile.delete()) {
            target.delete()
            throw IOException("staged file could not be released")
        }
        return RestoreSink.Inserted(
            contentUri = target.toURI().toString(),
            finalDisplayName = target.name,
        )
    }

    private fun safeName(displayName: String): String =
        File(displayName).name.takeIf { it.isNotBlank() && it != "." && it != ".." }
            ?: DEFAULT_NAME

    private fun uniqueTarget(name: String): File {
        val first = File(restoredDir, name)
        if (!first.exists()) return first
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = File(restoredDir, "$base ($index)$extension")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private companion object {
        const val DEFAULT_NAME = "restored.bin"
    }
}
