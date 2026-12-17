package com.example.gallerypoc.core.media

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.example.gallerypoc.core.model.MediaType

/** Android 11+ / API 29 MediaStore implementation of [MediaStoreSource]. */
class AndroidMediaStoreSource(context: Context) : MediaStoreSource {
    private val context: Context = context.applicationContext
    private val resolver: ContentResolver = this.context.contentResolver

    override val supportsGeneration: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    override fun mediaStoreVersion(): String = MediaStore.getVersion(context)

    override fun volumeNames(): List<String> =
        MediaStore.getExternalVolumeNames(context).sortedWith(
            compareBy<String> { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }.thenBy { it },
        )

    override fun visibleIds(volumeName: String, mediaTypes: Set<MediaType>): List<Long> {
        val collection = collectionUri(volumeName)
        val selection = mediaTypeSelection(mediaTypes)
        val sortOrder = "${MediaStore.MediaColumns._ID} ASC"
        val ids = ArrayList<Long>()
        val cursor = resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            selection,
            null,
            sortOrder,
        ) ?: error("MediaStore query returned no cursor")
        cursor.use {
            while (it.moveToNext()) {
                ids.add(it.getLong(0))
            }
        }
        return ids
    }

    override fun queryNewestFirst(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem> {
        val order = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC, " +
            "${MediaStore.MediaColumns._ID} DESC"
        return queryItems(
            volumeName = volumeName,
            mediaTypes = mediaTypes,
            selectionArgs = null,
            sortOrder = order,
            limit = limit,
            offset = offset,
        )
    }

    override fun queryModifiedSinceGeneration(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        sinceGeneration: Long,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem> {
        if (!supportsGeneration) return emptyList()
        val selection = "${mediaTypeSelection(mediaTypes)} AND " +
            "${MediaStore.MediaColumns.GENERATION_MODIFIED} > ?"
        val order = "${MediaStore.MediaColumns.GENERATION_MODIFIED} DESC, " +
            "${MediaStore.MediaColumns._ID} DESC"
        return queryItems(
            volumeName = volumeName,
            mediaTypes = mediaTypes,
            selectionArgs = arrayOf(sinceGeneration.toString()),
            sortOrder = order,
            extraSelection = selection,
            limit = limit,
            offset = offset,
        )
    }

    override fun queryModifiedSinceDateSec(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        sinceDateSec: Long,
        offset: Int,
        limit: Int,
    ): List<MediaStoreItem> {
        val selection = "${mediaTypeSelection(mediaTypes)} AND " +
            "${MediaStore.MediaColumns.DATE_MODIFIED} >= ?"
        val order = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC, " +
            "${MediaStore.MediaColumns._ID} DESC"
        return queryItems(
            volumeName = volumeName,
            mediaTypes = mediaTypes,
            selectionArgs = arrayOf(sinceDateSec.toString()),
            sortOrder = order,
            extraSelection = selection,
            limit = limit,
            offset = offset,
        )
    }

    override fun queryByIds(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        ids: List<Long>,
    ): List<MediaStoreItem> {
        if (ids.isEmpty()) return emptyList()
        val placeholders = ids.joinToString(separator = ",") { "?" }
        val selection = "${mediaTypeSelection(mediaTypes)} AND " +
            "${MediaStore.MediaColumns._ID} IN ($placeholders)"
        return queryItems(
            volumeName = volumeName,
            mediaTypes = mediaTypes,
            selectionArgs = ids.map { it.toString() }.toTypedArray(),
            sortOrder = "${MediaStore.MediaColumns._ID} DESC",
            extraSelection = selection,
        )
    }

    private fun queryItems(
        volumeName: String,
        mediaTypes: Set<MediaType>,
        selectionArgs: Array<String>?,
        sortOrder: String,
        extraSelection: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): List<MediaStoreItem> {
        val selection = extraSelection ?: mediaTypeSelection(mediaTypes)
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.RELATIVE_PATH)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.Files.FileColumns.MEDIA_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.DURATION)
            add(MediaStore.MediaColumns.BUCKET_ID)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            if (supportsGeneration) add(MediaStore.MediaColumns.GENERATION_MODIFIED)
        }.toTypedArray()

        val collection = collectionUri(volumeName)
        val items = ArrayList<MediaStoreItem>()
        val queryArgs = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            if (selectionArgs != null) {
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
            }
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sortOrder)
            if (limit != null) putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            if (offset != null) putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
        }
        val cursor = resolver.query(collection, projection, queryArgs, null)
            ?: error("MediaStore query returned no cursor")
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val relativeIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val displayIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val typeIdx = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val sizeIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val takenIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val modifiedIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val addedIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val widthIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val heightIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val durationIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val bucketIdIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameIdx = it.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val generationIdx = if (supportsGeneration) {
                it.getColumnIndexOrThrow(MediaStore.MediaColumns.GENERATION_MODIFIED)
            } else {
                -1
            }
            while (it.moveToNext()) {
                items.add(
                    readItem(
                        cursor = it,
                        collection = collection,
                        volumeName = volumeName,
                        idIdx = idIdx,
                        relativeIdx = relativeIdx,
                        displayIdx = displayIdx,
                        mimeIdx = mimeIdx,
                        typeIdx = typeIdx,
                        sizeIdx = sizeIdx,
                        takenIdx = takenIdx,
                        modifiedIdx = modifiedIdx,
                        addedIdx = addedIdx,
                        widthIdx = widthIdx,
                        heightIdx = heightIdx,
                        durationIdx = durationIdx,
                        bucketIdIdx = bucketIdIdx,
                        bucketNameIdx = bucketNameIdx,
                        generationIdx = generationIdx,
                    ),
                )
            }
        }
        return items
    }

    @Suppress("LongParameterList")
    private fun readItem(
        cursor: Cursor,
        collection: Uri,
        volumeName: String,
        idIdx: Int,
        relativeIdx: Int,
        displayIdx: Int,
        mimeIdx: Int,
        typeIdx: Int,
        sizeIdx: Int,
        takenIdx: Int,
        modifiedIdx: Int,
        addedIdx: Int,
        widthIdx: Int,
        heightIdx: Int,
        durationIdx: Int,
        bucketIdIdx: Int,
        bucketNameIdx: Int,
        generationIdx: Int,
    ): MediaStoreItem {
        val id = cursor.getLong(idIdx)
        val rawType = cursor.getInt(typeIdx)
        val mediaType = if (rawType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
            MediaType.VIDEO
        } else {
            MediaType.PHOTO
        }
        val mimeType = cursor.getString(mimeIdx) ?: if (mediaType == MediaType.VIDEO) {
            "video/*"
        } else {
            "image/*"
        }
        val dateTaken = if (cursor.isNull(takenIdx)) {
            null
        } else {
            cursor.getLong(takenIdx).takeIf { it > 0L }
        }
        val duration = if (cursor.isNull(durationIdx)) null else cursor.getLong(durationIdx)
        val dateModified = if (cursor.isNull(modifiedIdx)) 0L else cursor.getLong(modifiedIdx)
        val dateAdded = if (cursor.isNull(addedIdx)) 0L else cursor.getLong(addedIdx)
        val bucketId = cursor.getString(bucketIdIdx) ?: ""
        val bucketName = cursor.getString(bucketNameIdx) ?: bucketId
        val generation = if (generationIdx >= 0) cursor.getLong(generationIdx) else 0L
        return MediaStoreItem(
            volumeName = volumeName,
            mediaStoreId = id,
            contentUri = android.content.ContentUris.withAppendedId(collection, id).toString(),
            relativePath = cursor.getString(relativeIdx) ?: "",
            displayName = cursor.getString(displayIdx) ?: "",
            mimeType = mimeType,
            mediaType = mediaType,
            sizeBytes = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx),
            dateTakenMs = dateTaken,
            dateModifiedSec = dateModified,
            dateAddedSec = if (dateAdded > 0L) dateAdded else dateModified,
            generationModified = generation,
            width = if (cursor.isNull(widthIdx)) 0 else cursor.getInt(widthIdx),
            height = if (cursor.isNull(heightIdx)) 0 else cursor.getInt(heightIdx),
            durationMs = duration,
            bucketId = bucketId,
            bucketName = bucketName,
        )
    }

    private fun collectionUri(volumeName: String): Uri = MediaStore.Files.getContentUri(volumeName)

    private fun mediaTypeSelection(mediaTypes: Set<MediaType>): String {
        val values = buildList {
            if (MediaType.PHOTO in mediaTypes) {
                add(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString())
            }
            if (MediaType.VIDEO in mediaTypes) {
                add(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
            }
        }
        if (values.isEmpty()) return "0"
        return "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${values.joinToString(separator = ",")})"
    }
}

/** Reads MediaStore permissions for the current API level (PRD §10.1). */
class AndroidMediaAccessProvider(context: Context) : MediaAccessProvider {
    private val context: Context = context.applicationContext

    override fun currentAccess(): MediaAccess {
        val sdk = Build.VERSION.SDK_INT
        if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            val hasImages = isGranted(Manifest.permission.READ_MEDIA_IMAGES)
            val hasVideos = isGranted(Manifest.permission.READ_MEDIA_VIDEO)
            val hasSelected = sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            return when {
                hasImages && hasVideos -> MediaAccess.FULL
                hasImages || hasVideos || hasSelected -> MediaAccess.PARTIAL
                else -> MediaAccess.NONE
            }
        }
        return if (isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)) {
            MediaAccess.FULL
        } else {
            MediaAccess.NONE
        }
    }

    private fun isGranted(permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
