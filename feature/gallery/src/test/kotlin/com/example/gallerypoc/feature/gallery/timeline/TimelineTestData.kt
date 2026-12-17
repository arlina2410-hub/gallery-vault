package com.example.gallerypoc.feature.gallery.timeline

import com.example.gallerypoc.core.database.dao.TimelineSortRow
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.BackupIntent
import com.example.gallerypoc.core.model.HashStatus
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.core.model.SourceStatus

internal fun sortRow(
    id: Long,
    sortTimeMs: Long,
    volumeName: String = "external_primary",
    mediaType: MediaType = MediaType.PHOTO,
    contentUri: String = "content://media/$volumeName/file/$id",
    generationModified: Long = 1L,
): TimelineSortRow = TimelineSortRow(
    volumeName = volumeName,
    mediaStoreId = id,
    sortTimeMs = sortTimeMs,
    contentUri = contentUri,
    mediaType = mediaType,
    generationModified = generationModified,
    dateModifiedSec = sortTimeMs / 1_000L,
)

internal fun mediaEntity(
    id: Long,
    sortTimeMs: Long,
    mediaType: MediaType = MediaType.PHOTO,
    volumeName: String = "external_primary",
): LocalMediaEntity = LocalMediaEntity(
    volumeName = volumeName,
    mediaStoreId = id,
    contentUri = "content://media/$volumeName/file/$id",
    relativePath = "DCIM/Camera/",
    displayName = "IMG_$id.jpg",
    mimeType = if (mediaType == MediaType.VIDEO) "video/mp4" else "image/jpeg",
    mediaType = mediaType,
    sizeBytes = 1_024,
    dateTakenMs = sortTimeMs,
    dateModifiedSec = sortTimeMs / 1_000L,
    generationModified = 1L,
    sortTimeMs = sortTimeMs,
    bucketId = "camera",
    bucketName = "Camera",
    isFavorite = false,
    hashStatus = HashStatus.NONE,
    fingerprint = "1024|1|1",
    backupIntent = BackupIntent.DEFAULT,
    sourceStatus = SourceStatus.PRESENT,
)

internal fun LocalMediaEntity.toSortRow(): TimelineSortRow = TimelineSortRow(
    volumeName = volumeName,
    mediaStoreId = mediaStoreId,
    sortTimeMs = sortTimeMs,
    contentUri = contentUri,
    mediaType = mediaType,
    generationModified = generationModified,
    dateModifiedSec = dateModifiedSec,
    isFavorite = isFavorite,
    durationMs = durationMs,
)
