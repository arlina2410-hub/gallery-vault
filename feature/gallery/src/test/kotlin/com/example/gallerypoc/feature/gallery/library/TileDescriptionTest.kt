package com.example.gallerypoc.feature.gallery.library

import org.junit.Assert.assertEquals
import org.junit.Test

class TileDescriptionTest {
    @Test
    fun descriptionIncludesTypeDateTimeFavoriteAndSelectedInStableOrder() {
        assertEquals(
            "Photo, 17 December 2026, 14:05, Favorite, Selected",
            formatTileDescription(
                typeLabel = "Photo",
                date = "17 December 2026",
                time = "14:05",
                duration = null,
                isFavorite = true,
                selected = true,
                favoriteLabel = "Favorite",
                selectedLabel = "Selected",
            ),
        )
    }

    @Test
    fun videoIncludesDurationAndOmitsInactiveStates() {
        assertEquals(
            "Video, 3 March 2025, 09:30, 1:02",
            formatTileDescription(
                typeLabel = "Video",
                date = "3 March 2025",
                time = "09:30",
                duration = "1:02",
                isFavorite = false,
                selected = false,
                favoriteLabel = "Favorite",
                selectedLabel = "Selected",
            ),
        )
        assertEquals(
            "Video, 3 March 2025, 09:30, Selected",
            formatTileDescription(
                typeLabel = "Video",
                date = "3 March 2025",
                time = "09:30",
                duration = null,
                isFavorite = false,
                selected = true,
                favoriteLabel = "Favorite",
                selectedLabel = "Selected",
            ),
        )
    }
}
