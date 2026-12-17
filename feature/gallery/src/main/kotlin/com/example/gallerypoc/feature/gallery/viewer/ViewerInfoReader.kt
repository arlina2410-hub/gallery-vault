package com.example.gallerypoc.feature.gallery.viewer

import android.content.ContentResolver
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GeoPoint(val latitude: Double, val longitude: Double)

enum class LocationReadStatus {
    NOT_REQUESTED,
    FOUND,
    NONE,
    UNAVAILABLE,
}

data class ViewerExif(
    val camera: String? = null,
    val lens: String? = null,
    val fNumber: Double? = null,
    val exposureSeconds: Double? = null,
    val iso: Int? = null,
    val focalLengthMm: Double? = null,
    val locationStatus: LocationReadStatus = LocationReadStatus.NOT_REQUESTED,
    val location: GeoPoint? = null,
) {
    val hasCameraFacts: Boolean
        get() = camera != null || lens != null || fNumber != null ||
            exposureSeconds != null || iso != null || focalLengthMm != null
}

/**
 * Reads image EXIF off the main thread. Location is only read when the caller passes
 * [includeLocation]; the UI requests ACCESS_MEDIA_LOCATION only after the user taps "Show
 * location". Nothing read here is logged.
 */
object ViewerInfoReader {
    suspend fun read(
        resolver: ContentResolver,
        entity: LocalMediaEntity,
        includeLocation: Boolean,
    ): ViewerExif = withContext(Dispatchers.IO) {
        if (entity.mediaType != MediaType.PHOTO) {
            return@withContext ViewerExif(
                locationStatus = if (includeLocation) {
                    LocationReadStatus.UNAVAILABLE
                } else {
                    LocationReadStatus.NOT_REQUESTED
                },
            )
        }
        val uri = Uri.parse(entity.contentUri)
        val base = runCatching {
            resolver.openInputStream(uri)?.use(::readCameraExif)
        }.getOrNull() ?: ViewerExif()
        if (!includeLocation) return@withContext base

        val status: Pair<LocationReadStatus, GeoPoint?> =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                LocationReadStatus.UNAVAILABLE to null
            } else {
                runCatching<Pair<LocationReadStatus, GeoPoint?>> {
                    val original = MediaStore.setRequireOriginal(uri)
                    val stream = resolver.openInputStream(original)
                        ?: return@runCatching (LocationReadStatus.UNAVAILABLE to null)
                    stream.use { input ->
                        val exif = ExifInterface(input)
                        val latLong = FloatArray(2)
                        if (exif.getLatLong(latLong)) {
                            LocationReadStatus.FOUND to GeoPoint(
                                latitude = latLong[0].toDouble(),
                                longitude = latLong[1].toDouble(),
                            )
                        } else {
                            LocationReadStatus.NONE to null
                        }
                    }
                }.getOrNull() ?: (LocationReadStatus.UNAVAILABLE to null)
            }
        base.copy(locationStatus = status.first, location = status.second)
    }

    private fun readCameraExif(stream: java.io.InputStream): ViewerExif {
        val exif = ExifInterface(stream)
        val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()?.takeIf { it.isNotEmpty() }
        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf { it.isNotEmpty() }
        val camera = listOfNotNull(model?.takeIf { it.contains(make.orEmpty(), ignoreCase = true) } ?: make, model)
            .distinct()
            .joinToString(" ")
            .takeIf { it.isNotBlank() }
        val lens = exif.getAttribute("LensModel")?.trim()?.takeIf { it.isNotEmpty() }
        val fNumber = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0.0 }
        val exposure = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0.0 }
        val iso = exif.getAttributeInt("PhotographicSensitivity", 0).takeIf { it > 0 }
            ?: exif.getAttributeInt("ISOSpeedRatings", 0).takeIf { it > 0 }
        val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0.0 }
        return ViewerExif(
            camera = camera,
            lens = lens,
            fNumber = fNumber,
            exposureSeconds = exposure,
            iso = iso,
            focalLengthMm = focal,
        )
    }
}
