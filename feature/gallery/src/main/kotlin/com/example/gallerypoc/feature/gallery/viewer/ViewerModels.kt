package com.example.gallerypoc.feature.gallery.viewer

import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutMode
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Everything needed to open the viewer on the same list and date context as the Library. */
data class ViewerLaunch(
    val key: MediaKey,
    val filter: TimelineFilter,
    val hiddenBucketIds: Set<String>,
    val layoutMode: TimelineLayoutMode,
    val today: LocalDate,
) {
    /**
     * Saveable string-only form for `rememberSaveable`; never contains media names or paths,
     * only IDs needed to rebuild the same query.
     */
    fun toSaveableList(): List<String> = buildList {
        add(key.volumeName)
        add(key.mediaStoreId.toString())
        add(filter.name)
        add(layoutMode.name)
        add(today.toEpochDay().toString())
        val hidden = hiddenBucketIds.sorted()
        add(hidden.size.toString())
        addAll(hidden)
    }

    companion object {
        fun fromSaveableList(values: List<*>): ViewerLaunch? {
            if (values.size < 6) return null
            val volume = values[0] as? String ?: return null
            if (volume.isEmpty()) return null
            val id = (values[1] as? String)?.toLongOrNull() ?: return null
            val filter = TimelineFilter.fromSavedName(values[2] as? String)
            val mode = TimelineLayoutMode.entries.firstOrNull { it.name == values[3] } ?: return null
            val today = (values[4] as? String)?.toLongOrNull()
                ?.let { runCatching { LocalDate.ofEpochDay(it) }.getOrNull() }
                ?: return null
            val hiddenCount = (values[5] as? String)?.toIntOrNull() ?: return null
            if (hiddenCount < 0 || values.size != 6 + hiddenCount) return null
            val hidden = values.subList(6, values.size).map { it as? String ?: return null }.toSet()
            return ViewerLaunch(
                key = MediaKey(volume, id),
                filter = filter,
                hiddenBucketIds = hidden,
                layoutMode = mode,
                today = today,
            )
        }
    }
}

val LocalMediaEntity.mediaKey: MediaKey get() = MediaKey(volumeName, mediaStoreId)

/** Shared-element key linking a Library tile and a Viewer page. */
fun MediaKey.viewerSharedKey(): String = "media:$stableId"

/** Playback speed choices required by the viewer video controls. */
object PlaybackSpeeds {
    const val NORMAL: Float = 1f
    val ALL: List<Float> = listOf(0.5f, 1f, 1.5f, 2f)

    fun label(speed: Float): String = when {
        abs(speed - 0.5f) < 0.001f -> "0.5\u00d7"
        abs(speed - 1.5f) < 0.001f -> "1.5\u00d7"
        speed == speed.roundToInt().toFloat() -> "${speed.roundToInt()}\u00d7"
        else -> String.format(Locale.US, "%.1f\u00d7", speed)
    }
}

/** Pure policy for the API 30+ system delete request vs the API 29 confirmation flow. */
object ViewerDeletePolicy {
    const val SYSTEM_DELETE_REQUEST_SDK: Int = 30

    fun usesSystemDeleteRequest(sdkInt: Int): Boolean = sdkInt >= SYSTEM_DELETE_REQUEST_SDK

    fun needsInAppConfirmation(sdkInt: Int): Boolean = !usesSystemDeleteRequest(sdkInt)
}

/** Pure text formatting for the P5 info sheet and video chrome, unit-tested on the JVM. */
object ViewerFacts {
    fun formatBytes(bytes: Long, locale: Locale = Locale.getDefault()): String {
        if (bytes < 0) return "\u2014"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024.0
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit += 1
        }
        val pattern = if (value >= 100.0) "%.0f %s" else "%.1f %s"
        return String.format(locale, pattern, value, units[unit])
    }

    fun formatResolution(width: Int, height: Int): String? =
        if (width > 0 && height > 0) "$width \u00d7 $height" else null

    fun formatAperture(fNumber: Double?): String? =
        fNumber?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "f/%.1f", it) }

    fun formatShutter(seconds: Double?): String? {
        val value = seconds?.takeIf { it > 0.0 } ?: return null
        return if (value >= 1.0) {
            String.format(Locale.US, "%.1f s", value)
        } else {
            val denominator = (1.0 / value).roundToInt().coerceAtLeast(1)
            "1/$denominator s"
        }
    }

    fun formatIso(iso: Int?): String? = iso?.takeIf { it > 0 }?.toString()

    fun formatFolder(relativePath: String): String? =
        relativePath.trim().trim('/').takeIf { it.isNotEmpty() }

    fun formatFocalLength(mm: Double?): String? =
        mm?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.0f mm", it) }

    fun formatCoordinates(latitude: Double, longitude: Double): String =
        String.format(Locale.US, "%.5f, %.5f", latitude, longitude)

    /** Playback clock with tabular-friendly ASCII digits: `0:00`, `12:05`, `1:02:03`. */
    fun formatPlaybackTime(positionMs: Long): String {
        val totalSeconds = positionMs.coerceAtLeast(0L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }
}

/** Keeps paging anchored to the current media ID even when the library list changes. */
object ViewerPaging {
    fun indexOfKey(keys: List<MediaKey>, target: MediaKey?): Int =
        if (target == null) -1 else keys.indexOf(target)

    fun fallbackIndex(preferred: Int, size: Int): Int? =
        if (size <= 0) null else preferred.coerceIn(0, size - 1)
}
