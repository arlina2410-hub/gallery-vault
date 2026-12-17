package com.example.gallerypoc.feature.gallery.thumbnails

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.feature.gallery.timeline.OnThisDayItem

/** Coil request for a tile in the timeline. */
fun LocalMediaEntity.thumbnailRequest(): MediaThumbnailRequest = MediaThumbnailRequest(
    volumeName = volumeName,
    mediaStoreId = mediaStoreId,
    contentUri = contentUri,
    generationModified = generationModified,
    dateModifiedSec = dateModifiedSec,
)

/** Coil request for a small tile in the "On this day" row. */
fun OnThisDayItem.thumbnailRequest(): MediaThumbnailRequest = MediaThumbnailRequest(
    volumeName = key.volumeName,
    mediaStoreId = key.mediaStoreId,
    contentUri = contentUri,
    generationModified = generationModified,
    dateModifiedSec = dateModifiedSec,
)
