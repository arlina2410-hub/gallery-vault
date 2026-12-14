package com.example.gallerypoc.core.media

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/** Metadata used to prove a source did not change between the start and end of staging. */
data class SourceSnapshot(
    /** -1 when the provider cannot report a size. */
    val sizeBytes: Long,
    val dateModifiedSec: Long,
    val generationModified: Long,
)

/**
 * The bytes and metadata of one local original. [ContentUriSource] is the Android adapter; tests
 * implement this directly so staging logic stays a plain JVM unit.
 */
interface StagingSource {
    fun snapshot(): SourceSnapshot

    fun openStream(): InputStream
}

/** Injectable free-space probe; production uses [FileStoreFreeSpace]. */
fun interface FreeSpaceProvider {
    fun freeBytes(directory: File): Long
}

object FileStoreFreeSpace : FreeSpaceProvider {
    override fun freeBytes(directory: File): Long = directory.usableSpace
}

/**
 * Streams a picked `content://` item into app-private staging while hashing it (PRD §8.2 step 1).
 * The staging file only appears under its final `.bin` name after the copy, hash and source
 * snapshots agree; every failure path deletes the partial file.
 */
class StagingManager(
    private val stagingDir: File,
    private val freeSpace: FreeSpaceProvider = FileStoreFreeSpace,
    private val reserveBytes: Long = DEFAULT_RESERVE_BYTES,
) {
    init {
        require(reserveBytes >= 0) { "reserveBytes must be non-negative" }
    }

    suspend fun stage(source: StagingSource, expectedSha256: String): StagingResult =
        withContext(Dispatchers.IO) {
            if (!ensureStagingDir()) return@withContext StagingResult.Failed("staging directory unavailable")

            val before = try {
                source.snapshot()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@withContext StagingResult.Failed("source metadata unavailable")
            }
            if (before.sizeBytes < 0) {
                return@withContext StagingResult.Failed("source size unavailable")
            }

            val requiredBytes = before.sizeBytes + reserveBytes
            val freeBytes = freeSpace.freeBytes(stagingDir)
            if (freeBytes < requiredBytes) {
                return@withContext StagingResult.LowStorage(freeBytes, requiredBytes)
            }

            val part = File(stagingDir, "stage-${UUID.randomUUID()}.part")
            try {
                val hashed = FileOutputStream(part).use { output ->
                    source.openStream().use { input ->
                        StreamingSha256.copyAndHash(input, output)
                    }
                }
                val after = source.snapshot()
                val stagedBytes = part.length()
                val unchanged = before == after &&
                    stagedBytes == before.sizeBytes &&
                    hashed.bytes == stagedBytes
                if (!unchanged || !hashed.sha256.equals(expectedSha256, ignoreCase = true)) {
                    part.delete()
                    return@withContext StagingResult.SourceChanged
                }
                val staged = File(stagingDir, part.name.removeSuffix(".part") + ".bin")
                if (!part.renameTo(staged)) {
                    part.delete()
                    return@withContext StagingResult.Failed("staging file could not be finalized")
                }
                StagingResult.Staged(
                    file = staged,
                    sha256 = hashed.sha256,
                    sizeBytes = stagedBytes,
                    sourceSnapshot = before,
                )
            } catch (cancelled: CancellationException) {
                part.delete()
                throw cancelled
            } catch (_: IOException) {
                part.delete()
                StagingResult.Failed("staging I/O error")
            } catch (_: SecurityException) {
                part.delete()
                StagingResult.Failed("source access denied")
            }
        }

    /** Terminal-state cleanup. Only files inside this manager's staging directory are removed. */
    fun cleanup(stagedFile: File): Boolean {
        val staging = runCatching { stagingDir.canonicalFile }.getOrNull() ?: return false
        val target = runCatching { stagedFile.canonicalFile }.getOrNull() ?: return false
        if (target.parentFile != staging) return false
        return !target.exists() || target.delete()
    }

    /**
     * Startup-recovery orphan sweep (PRD §8.6 step 1): everything not referenced by an `IN_FLIGHT`
     * attempt is deleted. The caller passes `upload_attempts.staged_file_path` values.
     */
    fun sweepOrphans(inFlightStagedPaths: Collection<String>): Int {
        if (!stagingDir.isDirectory) return 0
        val keep = inFlightStagedPaths.mapNotNullTo(HashSet()) {
            runCatching { File(it).canonicalPath }.getOrNull()
        }
        var deleted = 0
        for (file in stagingDir.listFiles().orEmpty()) {
            if (!file.isFile) continue
            val path = runCatching { file.canonicalPath }.getOrNull() ?: continue
            if (path !in keep && file.delete()) deleted++
        }
        return deleted
    }

    private fun ensureStagingDir(): Boolean =
        stagingDir.isDirectory || stagingDir.mkdirs()

    companion object {
        /** PRD §8.2 step 1: `free >= size + 256 MiB`. */
        const val DEFAULT_RESERVE_BYTES: Long = 256L * 1024 * 1024
    }
}

sealed interface StagingResult {
    data class Staged(
        val file: File,
        val sha256: String,
        val sizeBytes: Long,
        /** Identical metadata captured before and after the copy. */
        val sourceSnapshot: SourceSnapshot,
    ) : StagingResult

    /** Metadata changed during the copy or the staged hash is not the expected blob hash. */
    data object SourceChanged : StagingResult

    data class LowStorage(val freeBytes: Long, val requiredBytes: Long) : StagingResult

    /** Sanitized reason; never contains a path, file name or other PII. */
    data class Failed(val reason: String) : StagingResult
}

/**
 * The only `Uri`-aware staging adapter. Query failures on picker URIs degrade to size-only and
 * then descriptor-size probing; an unknown size fails closed in [StagingManager].
 */
class ContentUriSource(
    private val resolver: ContentResolver,
    private val uri: Uri,
) : StagingSource {
    override fun snapshot(): SourceSnapshot {
        var sizeBytes = -1L
        var dateModifiedSec = 0L
        var generationModified = 0L
        val columns = buildList {
            add(OpenableColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.GENERATION_MODIFIED)
            }
        }.toTypedArray()
        try {
            resolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.longOrNull(OpenableColumns.SIZE)?.let { sizeBytes = it }
                    cursor.longOrNull(MediaStore.MediaColumns.DATE_MODIFIED)?.let { dateModifiedSec = it }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        cursor.longOrNull(MediaStore.MediaColumns.GENERATION_MODIFIED)
                            ?.let { generationModified = it }
                    }
                }
            }
        } catch (_: Exception) {
            // Some picker URIs do not expose MediaStore columns; fall through to the descriptors.
        }
        if (sizeBytes < 0) {
            sizeBytes = descriptorSize()
        }
        return SourceSnapshot(sizeBytes, dateModifiedSec, generationModified)
    }

    override fun openStream(): InputStream =
        resolver.openInputStream(uri) ?: throw IOException("source has no input stream")

    private fun descriptorSize(): Long {
        try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                if (descriptor.length >= 0) return descriptor.length
            }
        } catch (_: Exception) {
            // Try the plain file descriptor below.
        }
        try {
            resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                if (descriptor.statSize >= 0) return descriptor.statSize
            }
        } catch (_: Exception) {
            // Unknown size; StagingManager fails closed.
        }
        return -1L
    }
}

private fun Cursor.longOrNull(columnName: String): Long? {
    val index = getColumnIndex(columnName)
    if (index < 0 || isNull(index)) return null
    return getLong(index)
}
