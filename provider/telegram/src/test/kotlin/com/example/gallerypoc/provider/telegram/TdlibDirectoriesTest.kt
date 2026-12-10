package com.example.gallerypoc.provider.telegram

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TdlibDirectoriesTest {
    @Test
    fun productionAndTestDcUseSeparateDirectories() {
        val root = File("tdlib")

        val live = tdlibDirectories(root, useTestDc = false)
        val test = tdlibDirectories(root, useTestDc = true)

        assertEquals(File(root, "live/database"), live.database)
        assertEquals(File(root, "live/files"), live.files)
        assertEquals(File(root, "test/database"), test.database)
        assertEquals(File(root, "test/files"), test.files)
        assertNotEquals(live.database, test.database)
    }
}
