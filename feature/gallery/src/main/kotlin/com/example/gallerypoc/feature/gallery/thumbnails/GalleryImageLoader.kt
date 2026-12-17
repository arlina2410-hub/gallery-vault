package com.example.gallerypoc.feature.gallery.thumbnails

import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath

/** Builds the single app ImageLoader with the MediaStore thumbnail fetcher and RAM-sized caches. */
fun createGalleryImageLoader(context: Context): ImageLoader {
    val appContext = context.applicationContext
    val sizes = ThumbnailCacheSizing.forContext(appContext)
    return ImageLoader.Builder(appContext)
        .components {
            add(MediaThumbnailKeyer())
            // Variant hooks run before the MediaStore fetcher so debug synthetic requests
            // (volume "debug_synthetic" / scheme "synthetic") never reach ContentResolver.
            addVariantImageComponents(appContext)
            add(MediaThumbnailFetcher.Factory(appContext.contentResolver))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizeBytes(sizes.memoryBytes)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(appContext.cacheDir.resolve(CACHE_DIRECTORY).toOkioPath())
                .maxSizeBytes(sizes.diskBytes)
                .build()
        }
        .build()
}

/** Installs the loader before any screen composes; safe if called more than once. */
fun installGalleryImageLoader(context: Context) {
    val appContext = context.applicationContext
    SingletonImageLoader.setSafe { createGalleryImageLoader(appContext) }
}

private const val CACHE_DIRECTORY = "media-thumbnails"
