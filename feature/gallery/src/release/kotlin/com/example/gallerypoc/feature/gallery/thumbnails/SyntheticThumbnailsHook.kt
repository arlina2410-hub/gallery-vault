package com.example.gallerypoc.feature.gallery.thumbnails

import android.content.Context
import coil3.ComponentRegistry

/** Release builds never register the debug-only synthetic placeholder fetcher. */
internal fun ComponentRegistry.Builder.addVariantImageComponents(
    @Suppress("UNUSED_PARAMETER") context: Context,
) = Unit
