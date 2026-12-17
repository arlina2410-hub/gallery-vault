package com.example.gallerypoc.feature.gallery.thumbnails

import android.app.ActivityManager
import android.content.Context
import kotlin.math.min

data class ThumbnailCacheSizes(
    val memoryBytes: Long,
    val diskBytes: Long,
)

/**
 * Thumbnail cache budgets derived from device RAM rather than disk free space.
 *
 * Memory uses a fraction of the app's memory class; disk uses a small fraction of total device
 * RAM. Low-RAM devices get smaller clamped budgets on both. Both values are conservative enough
 * that JPEG thumbnails never compete with the user's originals.
 */
object ThumbnailCacheSizing {
    private const val MIB: Long = 1024L * 1024L
    private const val NORMAL_MEMORY_MIN: Long = 24L * MIB
    private const val NORMAL_MEMORY_MAX: Long = 128L * MIB
    private const val LOW_RAM_MEMORY_MIN: Long = 8L * MIB
    private const val LOW_RAM_MEMORY_MAX: Long = 24L * MIB
    private const val NORMAL_DISK_MIN: Long = 48L * MIB
    private const val NORMAL_DISK_MAX: Long = 384L * MIB
    private const val LOW_RAM_DISK_MIN: Long = 16L * MIB
    private const val LOW_RAM_DISK_MAX: Long = 64L * MIB

    fun forDevice(
        isLowRam: Boolean,
        memoryClassMb: Int,
        totalRamBytes: Long,
    ): ThumbnailCacheSizes {
        val memoryClassBytes = memoryClassMb.coerceAtLeast(16).toLong() * MIB
        val memoryBytes = if (isLowRam) {
            (memoryClassBytes / 8L).coerceIn(LOW_RAM_MEMORY_MIN, LOW_RAM_MEMORY_MAX)
        } else {
            (memoryClassBytes / 4L).coerceIn(NORMAL_MEMORY_MIN, NORMAL_MEMORY_MAX)
        }
        val safeRam = totalRamBytes.coerceAtLeast(0L)
        val diskBytes = if (isLowRam) {
            (safeRam / 96L).coerceIn(LOW_RAM_DISK_MIN, LOW_RAM_DISK_MAX)
        } else {
            (safeRam / 48L).coerceIn(NORMAL_DISK_MIN, NORMAL_DISK_MAX)
        }
        return ThumbnailCacheSizes(memoryBytes = memoryBytes, diskBytes = diskBytes)
    }

    fun forContext(context: Context): ThumbnailCacheSizes {
        val appContext = context.applicationContext
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = activityManager?.isLowRamDevice == true
        val memoryClassMb = min(
            activityManager?.memoryClass ?: 128,
            activityManager?.largeMemoryClass ?: Int.MAX_VALUE,
        ).coerceAtLeast(16)
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val totalRam = memoryInfo.totalMem.takeIf { it > 0L } ?: (2L * 1024L * MIB)
        return forDevice(isLowRam = isLowRam, memoryClassMb = memoryClassMb, totalRamBytes = totalRam)
    }
}
