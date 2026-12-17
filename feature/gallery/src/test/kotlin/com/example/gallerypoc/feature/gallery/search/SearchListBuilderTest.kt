package com.example.gallerypoc.feature.gallery.search

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class SearchListBuilderTest {
    private val utc = ZoneOffset.UTC

    private fun media(id: Long, sortTimeMs: Long, dateAddedSec: Long): LocalMediaEntity =
        LocalMediaEntity(
            volumeName = "external_primary",
            mediaStoreId = id,
            contentUri = "content://media/external_primary/file/$id",
            relativePath = "DCIM/Camera/",
            displayName = "IMG_$id.jpg",
            mimeType = "image/jpeg",
            mediaType = MediaType.PHOTO,
            sizeBytes = 1_000,
            dateTakenMs = sortTimeMs,
            dateModifiedSec = sortTimeMs / 1_000L,
            dateAddedSec = dateAddedSec,
            generationModified = 1,
            sortTimeMs = sortTimeMs,
            bucketId = "camera",
            bucketName = "Camera",
            hashStatus = HashStatus.NONE,
            fingerprint = "fp-$id",
            backupIntent = BackupIntent.DEFAULT,
            sourceStatus = SourceStatus.PRESENT,
        )

    @Test
    fun dateSortsInsertHeadersOnlyOnDateChange() {
        val day1 = LocalDate.of(2025, 3, 1).atStartOfDay(utc).toInstant().toEpochMilli()
        val day2 = LocalDate.of(2025, 3, 2).atStartOfDay(utc).toInstant().toEpochMilli()
        val items = listOf(
            media(1, day2 + 1_000, day2 / 1_000),
            media(2, day2, day2 / 1_000),
            media(3, day1 + 2_000, day1 / 1_000),
        )
        val rows = SearchListBuilder.build(items, GallerySort.DATE_TAKEN, utc)
        assertEquals(
            listOf(
                SearchListItem.Header(LocalDate.of(2025, 3, 2)),
                SearchListItem.Media(items[0]),
                SearchListItem.Media(items[1]),
                SearchListItem.Header(LocalDate.of(2025, 3, 1)),
                SearchListItem.Media(items[2]),
            ),
            rows,
        )
    }

    @Test
    fun dateAddedHeadersUseDateAddedNotSortTime() {
        val taken = LocalDate.of(2025, 3, 1).atStartOfDay(utc).toInstant().toEpochMilli()
        val added = LocalDate.of(2025, 4, 2).atStartOfDay(utc).toInstant().toEpochMilli() / 1_000L
        val item = media(1, sortTimeMs = taken, dateAddedSec = added)
        val rows = SearchListBuilder.build(listOf(item), GallerySort.DATE_ADDED, utc)
        assertEquals(
            listOf(SearchListItem.Header(LocalDate.of(2025, 4, 2)), SearchListItem.Media(item)),
            rows,
        )
    }

    @Test
    fun nameAndSizeSortsProduceNoDateHeaders() {
        val item = media(1, sortTimeMs = 1_000, dateAddedSec = 1)
        for (sort in listOf(GallerySort.NAME, GallerySort.SIZE)) {
            assertEquals(
                listOf(SearchListItem.Media(item)),
                SearchListBuilder.build(listOf(item), sort, utc),
            )
            assertNull(SearchListBuilder.dateFor(item, sort, utc))
        }
    }
}
