package com.example.gallerypoc.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GalleryMigrationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(GalleryDatabase.FILE_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(GalleryDatabase.FILE_NAME)
    }

    @Test
    fun migration1To2PreservesRowsAndAddsSortIndex() = runBlocking {
        createVersion1Database(context)

        val db = GalleryDatabase.open(context)
        try {
            val writable = db.openHelper.writableDatabase
            assertEquals(2, writable.version)

            val preserved = db.localMediaDao().find("external_primary", 7)
            assertNotNull(preserved)
            assertEquals("Camera", preserved?.bucketName)
            assertEquals(true, preserved?.isFavorite)
            assertEquals(100_000L, db.timelineDao().timelineRows("ALL", listOf("\u0000__none__")).single().sortTimeMs)

            val indices = mutableSetOf<String>()
            writable.query("PRAGMA index_list(`local_media`)").use { cursor ->
                val nameColumn = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) indices += cursor.getString(nameColumn)
            }
            assertTrue(
                "missing timeline index: $indices",
                "index_local_media_sort_time_ms_media_store_id" in indices,
            )
        } finally {
            db.close()
        }
    }

    private fun createVersion1Database(context: Context) {
        val schemaFile = listOf(
            File("schemas/com.example.gallerypoc.core.database.GalleryDatabase/1.json"),
            File("../core/database/schemas/com.example.gallerypoc.core.database.GalleryDatabase/1.json"),
            File("core/database/schemas/com.example.gallerypoc.core.database.GalleryDatabase/1.json"),
        ).firstOrNull { it.isFile } ?: error("1.json not found from ${File(".").absolutePath}")
        val database = JSONObject(schemaFile.readText()).getJSONObject("database")
        val target = context.getDatabasePath(GalleryDatabase.FILE_NAME)
        target.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(target, null)
        try {
            val entities = database.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                sqlite.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    sqlite.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tableName))
                }
            }
            val setup = database.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sqlite.execSQL(setup.getString(i))
            sqlite.execSQL(
                "INSERT INTO local_media (" +
                    "volume_name, media_store_id, content_uri, relative_path, display_name, mime_type, " +
                    "media_type, size_bytes, date_taken_ms, date_modified_sec, generation_modified, " +
                    "sort_time_ms, width, height, duration_ms, bucket_id, bucket_name, is_favorite, " +
                    "blob_sha256, hash_status, fingerprint, backup_intent, source_status) VALUES (" +
                    "'external_primary', 7, 'content://media/external_primary/file/7', 'DCIM/Camera/', " +
                    "'IMG_7.jpg', 'image/jpeg', 'PHOTO', 1024, NULL, 100, 1, 100000, 0, 0, NULL, " +
                    "'bucket-7', 'Camera', 1, NULL, 'NONE', '1024|100|1', 'DEFAULT', 'PRESENT')",
            )
            sqlite.version = 1
        } finally {
            sqlite.close()
        }
    }
}
