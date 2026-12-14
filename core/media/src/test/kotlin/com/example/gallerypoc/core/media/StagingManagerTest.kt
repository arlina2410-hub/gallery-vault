package com.example.gallerypoc.core.media

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class StagingManagerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val content = "gallery staging content".toByteArray()
    private val contentSha = StreamingSha256.hash(ByteArrayInputStream(content))

    @Test
    fun `streams source into staging while hashing`() = runBlocking {
        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })
        val source = FakeSource(
            bytes = content,
            before = snapshot(content.size.toLong()),
            after = snapshot(content.size.toLong()),
        )

        val result = manager.stage(source, contentSha)

        assertTrue(result is StagingResult.Staged)
        val staged = result as StagingResult.Staged
        assertEquals(contentSha, staged.sha256)
        assertEquals(content.size.toLong(), staged.sizeBytes)
        assertEquals(snapshot(content.size.toLong()), staged.sourceSnapshot)
        assertTrue(staged.file.isFile)
        assertEquals(contentSha, StreamingSha256.hash(staged.file))
        assertEquals(0, dir.listFiles().orEmpty().count { it.name.endsWith(".part") })
    }

    @Test
    fun `metadata change during copy reports SourceChanged and leaves no file`() = runBlocking {
        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })
        val source = FakeSource(
            bytes = content,
            before = snapshot(content.size.toLong(), dateModifiedSec = 100),
            after = snapshot(content.size.toLong(), dateModifiedSec = 101),
        )

        assertEquals(StagingResult.SourceChanged, manager.stage(source, contentSha))
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `generation change during copy reports SourceChanged`() = runBlocking {
        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })
        val source = FakeSource(
            bytes = content,
            before = snapshot(content.size.toLong(), generationModified = 7),
            after = snapshot(content.size.toLong(), generationModified = 8),
        )

        assertEquals(StagingResult.SourceChanged, manager.stage(source, contentSha))
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `staged hash different from expected reports SourceChanged`() = runBlocking {        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })
        val source = FakeSource(content, snapshot(content.size.toLong()), snapshot(content.size.toLong()))
        val wrongSha = "0".repeat(64)

        assertEquals(StagingResult.SourceChanged, manager.stage(source, wrongSha))
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `copied byte count different from snapshot reports SourceChanged`() = runBlocking {
        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })
        val source = FakeSource(content, snapshot(content.size.toLong() + 5), snapshot(content.size.toLong() + 5))

        assertEquals(StagingResult.SourceChanged, manager.stage(source, contentSha))
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `free space below size plus reserve reports LowStorage without writing`() = runBlocking {
        val dir = temp.newFolder("staging")
        val reserve = 256L * 1024 * 1024
        val free = content.size + reserve - 1
        val manager = StagingManager(
            stagingDir = dir,
            freeSpace = { free },
            reserveBytes = reserve,
        )

        val result = manager.stage(
            FakeSource(content, snapshot(content.size.toLong()), snapshot(content.size.toLong())),
            contentSha,
        )

        assertEquals(StagingResult.LowStorage(free, content.size + reserve), result)
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `free space exactly size plus reserve is enough`() = runBlocking {
        val dir = temp.newFolder("staging")
        val reserve = 256L * 1024 * 1024
        val required = content.size + reserve
        val manager = StagingManager(
            stagingDir = dir,
            freeSpace = { required },
            reserveBytes = reserve,
        )

        val result = manager.stage(
            FakeSource(content, snapshot(content.size.toLong()), snapshot(content.size.toLong())),
            contentSha,
        )

        assertTrue(result is StagingResult.Staged)
    }

    @Test
    fun `unknown source size fails closed`() = runBlocking {
        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })

        val result = manager.stage(
            FakeSource(content, snapshot(-1), snapshot(-1)),
            contentSha,
        )

        assertTrue(result is StagingResult.Failed)
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `I O failure reports Failed and deletes the partial file`() = runBlocking {
        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })
        val source = FakeSource(content, snapshot(content.size.toLong()), snapshot(content.size.toLong())).apply {
            openError = IOException("simulated")
        }

        val result = manager.stage(source, contentSha)

        assertTrue(result is StagingResult.Failed)
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun `orphan sweep keeps only paths referenced by in-flight attempts`() {
        val dir = temp.newFolder("staging")
        val keep = File(dir, "stage-keep.bin").apply { writeBytes(content) }
        val orphanBin = File(dir, "stage-orphan.bin").apply { writeBytes(content) }
        val partial = File(dir, "stage-partial.part").apply { writeBytes(content) }
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })

        assertEquals(2, manager.sweepOrphans(listOf(keep.absolutePath)))

        assertTrue(keep.isFile)
        assertFalse(orphanBin.exists())
        assertFalse(partial.exists())
    }

    @Test
    fun `cleanup removes only files inside the staging directory`() {
        val dir = temp.newFolder("staging")
        val manager = StagingManager(stagingDir = dir, freeSpace = { Long.MAX_VALUE })
        val staged = File(dir, "stage-a.bin").apply { writeBytes(content) }
        val outside = temp.newFile("outside.bin").apply { writeBytes(content) }

        assertTrue(manager.cleanup(staged))
        assertFalse(staged.exists())
        assertTrue(manager.cleanup(staged))
        assertFalse(manager.cleanup(outside))
        assertTrue(outside.isFile)
    }

    private fun snapshot(
        size: Long,
        dateModifiedSec: Long = 1_700_000_000,
        generationModified: Long = 7,
    ) = SourceSnapshot(size, dateModifiedSec, generationModified)

    private class FakeSource(
        private val bytes: ByteArray,
        private val before: SourceSnapshot,
        private val after: SourceSnapshot,
    ) : StagingSource {
        private var opened = 0
        var openError: Exception? = null

        override fun snapshot(): SourceSnapshot = if (opened == 0) before else after

        override fun openStream(): InputStream {
            openError?.let { throw it }
            opened++
            return ByteArrayInputStream(bytes)
        }
    }
}
