package com.example.gallerypoc.feature.gallery.viewer

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Material modal sheet with local file facts and optional camera EXIF. The environment/details
 * are read on [kotlinx.coroutines.Dispatchers.IO] via [ViewerInfoReader]. Location permission is
 * requested only when the user taps the explicit "Show location" action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewerInfoSheet(
    entity: LocalMediaEntity,
    formatter: TimelineFormatter,
    zoneId: ZoneId,
    onDismiss: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val context = LocalContext.current
    val resolver = context.contentResolver
    val key = entity.mediaKey
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val closeSheet: () -> Unit = {
        scope.launch {
            sheetState.hide()
            onDismiss()
        }
    }

    var exif by remember(key) { mutableStateOf<ViewerExif?>(null) }
    var includeLocation by remember(key) { mutableStateOf(false) }
    var readingLocation by remember(key) { mutableStateOf(false) }
    var locationDenied by remember(key) { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            locationDenied = false
            readingLocation = true
            includeLocation = true
        } else {
            readingLocation = false
            locationDenied = true
        }
    }

    val requestLocation: () -> Unit = {
        val granted = context.checkSelfPermission(
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            locationDenied = false
            readingLocation = true
            includeLocation = true
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }
    }

    LaunchedEffect(key, includeLocation) {
        if (entity.mediaType != MediaType.PHOTO) return@LaunchedEffect
        if (includeLocation) readingLocation = true
        exif = ViewerInfoReader.read(resolver, entity, includeLocation)
        if (includeLocation) readingLocation = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = GalleryTheme.shapes.sheet,
        containerColor = colors.surface,
        contentColor = colors.ink,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.inkMuted) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg)
                .padding(bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.viewer_details),
                    style = typography.title,
                    color = colors.ink,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                IconButton(onClick = closeSheet) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.viewer_close),
                        tint = colors.ink,
                    )
                }
            }

            InfoItem(
                label = stringResource(R.string.viewer_info_date),
                value = formatter.tileDateTime(entity.sortTimeMs, zoneId),
            )
            InfoItem(
                label = stringResource(R.string.viewer_info_name),
                value = entity.displayName.ifBlank { stringResource(R.string.viewer_unknown_value) },
            )
            InfoItem(
                label = stringResource(R.string.viewer_info_folder),
                value = ViewerFacts.formatFolder(entity.relativePath)
                    ?: stringResource(R.string.viewer_unknown_value),
            )
            InfoItem(
                label = stringResource(R.string.viewer_info_size),
                value = ViewerFacts.formatBytes(entity.sizeBytes),
            )
            ViewerFacts.formatResolution(entity.width, entity.height)?.let { resolution ->
                InfoItem(
                    label = stringResource(R.string.viewer_info_resolution),
                    value = resolution,
                )
            }
            if (entity.mediaType == MediaType.VIDEO) {
                entity.durationMs?.takeIf { it > 0L }?.let { duration ->
                    InfoItem(
                        label = stringResource(R.string.viewer_info_duration),
                        value = formatter.videoDuration(duration)
                            ?: ViewerFacts.formatPlaybackTime(duration),
                    )
                }
            }

            if (entity.mediaType == MediaType.PHOTO) {
                val loaded = exif
                if (loaded == null) {
                    Text(
                        text = stringResource(R.string.viewer_info_reading),
                        style = typography.meta,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(top = spacing.md),
                    )
                } else if (loaded.hasCameraFacts) {
                    SectionTitle(stringResource(R.string.viewer_info_camera_section))
                    loaded.camera?.let {
                        InfoItem(label = stringResource(R.string.viewer_info_camera), value = it)
                    }
                    loaded.lens?.let {
                        InfoItem(label = stringResource(R.string.viewer_info_lens), value = it)
                    }
                    ViewerFacts.formatAperture(loaded.fNumber)?.let {
                        InfoItem(label = stringResource(R.string.viewer_info_aperture), value = it)
                    }
                    ViewerFacts.formatShutter(loaded.exposureSeconds)?.let {
                        InfoItem(label = stringResource(R.string.viewer_info_shutter), value = it)
                    }
                    ViewerFacts.formatIso(loaded.iso)?.let {
                        InfoItem(label = stringResource(R.string.viewer_info_iso), value = it)
                    }
                    ViewerFacts.formatFocalLength(loaded.focalLengthMm)?.let {
                        InfoItem(
                            label = stringResource(R.string.viewer_info_focal_length),
                            value = it,
                        )
                    }
                }

                SectionTitle(stringResource(R.string.viewer_info_location_section))
                when {
                    locationDenied -> {
                        InfoNote(stringResource(R.string.viewer_info_location_denied))
                        ShowLocationButton(onClick = requestLocation)
                    }

                    readingLocation -> {
                        val readingLabel = stringResource(R.string.viewer_info_reading_location)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            CircularProgressIndicator(
                                color = colors.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .size(16.dp)
                                    .semantics { contentDescription = readingLabel },
                            )
                            InfoNote(readingLabel)
                        }
                    }

                    loaded?.locationStatus == LocationReadStatus.FOUND && loaded.location != null -> {
                        InfoItem(
                            label = stringResource(R.string.viewer_info_location_section),
                            value = ViewerFacts.formatCoordinates(
                                loaded.location.latitude,
                                loaded.location.longitude,
                            ),
                        )
                    }

                    loaded?.locationStatus == LocationReadStatus.NONE ->
                        InfoNote(stringResource(R.string.viewer_info_location_none))

                    loaded?.locationStatus == LocationReadStatus.UNAVAILABLE ->
                        InfoNote(stringResource(R.string.viewer_info_location_unavailable))

                    else -> ShowLocationButton(onClick = requestLocation)
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Text(
        text = text,
        style = typography.section,
        color = colors.ink,
        modifier = Modifier
            .padding(top = spacing.lg)
            .semantics { heading() },
    )
}

@Composable
private fun InfoItem(label: String, value: String) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xxs),
    ) {
        Text(
            text = label,
            style = typography.meta,
            color = colors.inkMuted,
        )
        Text(
            text = value,
            style = typography.body,
            color = colors.ink,
            overflow = TextOverflow.Visible,
        )
    }
}

@Composable
private fun ShowLocationButton(onClick: () -> Unit) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    TextButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Filled.LocationOn,
            contentDescription = null,
            tint = colors.accent,
        )
        Spacer(modifier = Modifier.width(spacing.xs))
        Text(
            text = stringResource(R.string.viewer_info_show_location),
            style = typography.label,
            color = colors.accent,
        )
    }
}

@Composable
private fun InfoNote(text: String) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    Text(
        text = text,
        style = typography.meta,
        color = colors.inkMuted,
    )
}
