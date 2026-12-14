package com.example.gallerypoc.core.media

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class StagingManagerInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun stagesARealContentUriAndHashesIt() = runBlocking {
        val bytes = ByteArray(1_000_000) { (it % 253).toByte() }
        val source = File(context.cacheDir, "staging-source.bin").apply { writeBytes(bytes) }
        val stagingDir = File(context.cacheDir, "staging-test-1").apply { deleteRecursively() }
        val manager = StagingManager(stagingDir = stagingDir, freeSpace = { Long.MAX_VALUE })

        val result = manager.stage(
            ContentUriSource(context.contentResolver, Uri.fromFile(source)),
            StreamingSha256.hash(ByteArrayInputStream(bytes)),
        )

        assertTrue(result is StagingResult.Staged)
        val staged = result as StagingResult.Staged
        assertEquals(bytes.size.toLong(), staged.sizeBytes)
        assertTrue(staged.file.isFile)
        assertEquals(StreamingSha256.hash(staged.file), staged.sha256)
        stagingDir.deleteRecursively()
    }

    @Test
    fun lowFreeSpaceIsReportedBeforeCopying() = runBlocking {
        val source = File(context.cacheDir, "staging-source-low.bin").apply {
            writeBytes(ByteArray(64) { 1 })
        }
        val stagingDir = File(context.cacheDir, "staging-test-2").apply { deleteRecursively() }
        val manager = StagingManager(stagingDir = stagingDir, freeSpace = { 0L })

        val result = manager.stage(
            ContentUriSource(context.contentResolver, Uri.fromFile(source)),
            "0".repeat(64),
        )

        assertTrue(result is StagingResult.LowStorage)
        assertFalse(stagingDir.listFiles().orEmpty().any { it.isFile })
        stagingDir.deleteRecursively()
    }

    @Test
    fun orphanSweepRemovesUnreferencedStagingFiles() {
        val stagingDir = File(context.cacheDir, "staging-test-3").apply {
            deleteRecursively()
            mkdirs()
        }
        val keep = File(stagingDir, "stage-keep.bin").apply { writeBytes(byteArrayOf(1)) }
        val orphan = File(stagingDir, "stage-orphan.part").apply { writeBytes(byteArrayOf(2)) }
        val manager = StagingManager(stagingDir = stagingDir, freeSpace = { Long.MAX_VALUE })

        assertEquals(1, manager.sweepOrphans(listOf(keep.absolutePath)))
        assertTrue(keep.isFile)
        assertFalse(orphan.exists())
        stagingDir.deleteRecursively()
    }
}
