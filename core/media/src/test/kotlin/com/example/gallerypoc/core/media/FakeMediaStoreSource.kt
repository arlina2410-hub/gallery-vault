package com.example.gallerypoc.core.media

import com.example.gallerypoc.core.model.MediaType

internal class FakeAccessProvider(var access: MediaAccess = MediaAccess.FULL) : MediaAccessProvider {
    override fun currentAccess(): MediaAccess = access
}

internal class FakeMediaStoreSource(
    volumes: List<String> = listOf("external_primary"),
    var storeVersion: String = "v1",
    override val supportsGeneration: Boolean = true,
) : MediaStoreSource {
    private data class Entry(
        val item: MediaStoreItem,
        val visible: Boolean,
    )

    private val volumeList = volumes.toMutableList()
    private val entries = LinkedHashMap<Pair<String, Long>, Entry>()
    private var idCounter = 0L
    private var generationCounter = 0L

    val newestFirstCalls = mutableListOf<Pair<Int, Int>>()
    val generationQueries = mutableListOf<Long>()
    var lastDateThreshold: Long? = null

    fun add(
        volumeName: String = volumeList.first(),
        mediaStoreId: Long? = null,
        displayName: String = "IMG_$idCounter.jpg",
        mediaType: MediaType = MediaType.PHOTO,
        sizeBytes: Long = 1_024,
        dateTakenMs: Long? = null,
        dateModifiedSec: Long = 100,
        generationModified: Long? = null,
        relativePath: String = "DCIM/Camera/",
        mimeType: String? = null,
        width: Int = 100,
        height: Int = 100,
        durationMs: Long? = null,
        bucketId: String = "bucket-1",
        bucketName: String = "Camera",
        visible: Boolean = true,
    ): MediaStoreItem {
        val id = mediaStoreId ?: ++idCounter
        if (id > idCounter) idCounter = id
        val generation = when {
            !supportsGeneration -> 0L
            generationModified != null -> {
                if (generationModified > generationCounter) generationCounter = generationModified
                generationModified
            }
            else -> ++generationCounter
        }
        val resolvedName = if (mediaStoreId == null && displayName.startsWith("IMG_")) {
            if (mediaType == MediaType.VIDEO) "VID_$id.mp4" else "IMG_$id.jpg"
        } else {
            displayName
        }
        val resolvedMime = mimeType ?: if (mediaType == MediaType.VIDEO) {
            "video/mp4"
        } else {
            "image/jpeg"
        }
        val item = MediaStoreItem(
            volumeName = volumeName,
            mediaStoreId = id,
            contentUri = "content://media/$volumeName/file/$id",
            relativePath = relativePath,
            displayName = resolvedName,
            mimeType = resolvedMime,
            mediaType = mediaType,
            sizeBytes = sizeBytes,
            dateTakenMs = dateTakenMs,
            dateModifiedSec = dateModifiedSec,
            generationModified = generation,
            width = width,
            height = height,
            durationMs = durationMs,
            bucketId = bucketId,
            bucketName = bucketName,
        )
        entries[volumeName to id] = Entry(item, visible)
        return item
    }

    fun update(
        id: Long,
        volumeName: String = volumeList.first(),
        bumpGeneration: Boolean = true,
        transform: (MediaStoreItem) -> MediaStoreItem,
    ): MediaStoreItem {
        val key = volumeName to id
        val entry = entries.getValue(key)
        var updated = transform(entry.item)
        if (supportsGeneration && bumpGeneration) {
            generationCounter += 1
            updated = updated.copy(generationModified = generationCounter)
        }
        entries[key] = Entry(updated, entry.visible)
        return updated
    }

    fun delete(id: Long, volumeName: String = volumeList.first()) {
        entries.remove(volumeName to id)
    }

    fun setVisible(id: Long, visible: Boolean, volumeName: String = volumeList.first()) {
        val key = volumeName to id
        entries[key] = entries.getValue(key).copy(visible = visible)
    }

    override fun mediaStoreVersion(): String = storeVersion

    override fun volumeNames(): List<String> = volumeList.toList()

    override fun visibleIds(volumeName: String, mediaTypes: Set<MediaType>): List<Long> =
        visibleItems(volumeName, mediaTypes).map { it.mediaStoreId }.sorted()

    override fun queryNewestFirst(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem> {
        newestFirstCalls.add(offset to limit)
        return visibleItems(volumeName, mediaTypes)
            .sortedWith(
                compareByDescending<MediaStoreItem> { it.sortTimeMs() }
                    .thenByDescending { it.mediaStoreId },
            )
            .drop(offset)
            .take(limit)
    }

    override fun queryModifiedSinceGeneration(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        sinceGeneration: Long,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem> {
        generationQueries.add(sinceGeneration)
        return visibleItems(volumeName, mediaTypes)
            .filter { it.generationModified > sinceGeneration }
            .sortedWith(
                compareByDescending<MediaStoreItem> { it.generationModified }
                    .thenByDescending { it.mediaStoreId },
            )
            .drop(offset)
            .take(limit)
    }

    override fun queryModifiedSinceDateSec(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        sinceDateSec: Long,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem> {
        lastDateThreshold = sinceDateSec
        return visibleItems(volumeName, mediaTypes)
            .filter { it.dateModifiedSec >= sinceDateSec }
            .sortedWith(
                compareByDescending<MediaStoreItem> { it.dateModifiedSec }
                    .thenByDescending { it.mediaStoreId },
            )
            .drop(offset)
            .take(limit)
    }

    override fun queryByIds(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        ids: List<Long>,
    ): List<MediaStoreItem> {
        val idSet = ids.toHashSet()
        return visibleItems(volumeName, mediaTypes).filter { it.mediaStoreId in idSet }
    }

    private fun visibleItems(
        volumeName: String,
        mediaTypes: Set<MediaType>,
    ): List<MediaStoreItem> = entries.values
        .asSequence()
        .filter { it.visible }
        .map { it.item }
        .filter { it.volumeName == volumeName && it.mediaType in mediaTypes }
        .toList()
}
