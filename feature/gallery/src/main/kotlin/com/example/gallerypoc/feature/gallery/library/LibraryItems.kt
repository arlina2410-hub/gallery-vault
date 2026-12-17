package com.example.gallerypoc.feature.gallery.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import coil3.compose.AsyncImage
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.media.MediaAccess
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.thumbnails.thumbnailRequest
import com.example.gallerypoc.feature.gallery.timeline.DayHeaderKey
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.MonthHeaderKey
import com.example.gallerypoc.feature.gallery.timeline.OnThisDayMemories
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayout
import com.example.gallerypoc.feature.gallery.timeline.TimelineRow
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun DayHeaderRow(
    header: TimelineRow.Header,
    formatter: TimelineFormatter,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    val key = header.key
    if (key !is DayHeaderKey) return
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    Text(
        text = formatter.dayHeader(key.date, today),
        style = typography.section,
        color = colors.ink,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.sm)
            .semantics { heading() },
    )
}

@Composable
internal fun MonthHeaderRow(
    header: TimelineRow.Header,
    formatter: TimelineFormatter,
    modifier: Modifier = Modifier,
) {
    val key = header.key
    if (key !is MonthHeaderKey) return
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    Text(
        text = formatter.monthHeader(key.yearMonth),
        style = typography.section,
        color = colors.ink,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.sm)
            .semantics { heading() },
    )
}

@Composable
internal fun MediaTile(
    row: TimelineRow.Media,
    formatter: TimelineFormatter,
    zoneId: ZoneId,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val entity = row.entity
    val isVideo = entity.mediaType == MediaType.VIDEO
    val duration = formatter.videoDuration(entity.durationMs)
    val description = formatTileDescription(
        typeLabel = stringResource(
            if (isVideo) R.string.media_video_type else R.string.media_photo_type,
        ),
        date = formatter.tileDate(entity.sortTimeMs, zoneId),
        time = formatter.tileTime(entity.sortTimeMs, zoneId),
        duration = duration,
        isFavorite = entity.isFavorite,
        selected = selected,
        favoriteLabel = stringResource(R.string.library_favorite),
        selectedLabel = stringResource(R.string.library_selected_state),
    )
    val selectLabel = stringResource(R.string.library_select_item)
    val openLabel = stringResource(
        if (isVideo) R.string.library_open_video else R.string.library_open_photo,
    )

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(colors.surface)
            .then(
                if (selected) {
                    Modifier.border(3.dp, colors.accent)
                } else {
                    Modifier
                },
            )
            .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                this.selected = selected
                if (onLongClick != null) {
                    onLongClick(label = selectLabel) {
                        onLongClick()
                        true
                    }
                }
            },
    ) {
        AsyncImage(
            model = entity.thumbnailRequest(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(24.dp)
                    .background(colors.accent, CircleShape)
                    .border(2.dp, colors.onAccent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (duration != null) {
                Text(
                    text = duration,
                    style = typography.micro,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        if (entity.isFavorite) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(18.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

/**
 * TalkBack label for a tile: type, date, time, optional video duration, then favorite and
 * selected state. Kept as a pure function so the ordering is table-tested.
 */
internal fun formatTileDescription(
    typeLabel: String,
    date: String,
    time: String,
    duration: String?,
    isFavorite: Boolean,
    selected: Boolean,
    favoriteLabel: String,
    selectedLabel: String,
): String = buildList {
    add(typeLabel)
    add(date)
    add(time)
    if (!duration.isNullOrBlank()) add(duration)
    if (isFavorite) add(favoriteLabel)
    if (selected) add(selectedLabel)
}.joinToString(", ")

@Composable
internal fun MediaPlaceholder(modifier: Modifier = Modifier) {
    val colors = GalleryTheme.colors
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(colors.surface.copy(alpha = 0.55f))
            .clearAndSetSemantics {},
    )
}

@Composable
internal fun HeaderPlaceholder(modifier: Modifier = Modifier) {
    val colors = GalleryTheme.colors
    val spacing = GalleryTheme.spacing
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.sm)
            .height(22.dp)
            .background(colors.surface.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
            .clearAndSetSemantics {},
    )
}

@Composable
internal fun OnThisDayRow(
    memories: OnThisDayMemories,
    formatter: TimelineFormatter,
    zoneId: ZoneId,
    onOpen: (MediaKey) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (memories.isEmpty) return
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val years = memories.years.joinToString(", ")
    val count = pluralStringResource(
        R.plurals.library_on_this_day_count,
        memories.count,
        memories.count,
    )
    val subtitle = stringResource(R.string.library_on_this_day_subtitle, years, count)
    val dismissLabel = stringResource(R.string.library_on_this_day_dismiss)
    val photoLabel = stringResource(R.string.library_open_photo)
    val videoLabel = stringResource(R.string.library_open_video)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.xs),
        color = colors.surface,
        shape = GalleryTheme.shapes.albumCover,
    ) {
        Column(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.library_on_this_day_title),
                        style = typography.section,
                        color = colors.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = subtitle,
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = dismissLabel,
                        tint = colors.inkMuted,
                    )
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                contentPadding = PaddingValues(end = spacing.xs),
            ) {
                items(items = memories.items, key = { it.key.stableId }) { item ->
                    val isVideo = item.mediaType == MediaType.VIDEO
                    val description = formatTileDescription(
                        typeLabel = stringResource(
                            if (isVideo) R.string.media_video_type else R.string.media_photo_type,
                        ),
                        date = formatter.tileDate(item.sortTimeMs, zoneId),
                        time = formatter.tileTime(item.sortTimeMs, zoneId),
                        duration = formatter.videoDuration(item.durationMs),
                        isFavorite = item.isFavorite,
                        selected = false,
                        favoriteLabel = stringResource(R.string.library_favorite),
                        selectedLabel = stringResource(R.string.library_selected_state),
                    )
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.canvas)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = if (isVideo) videoLabel else photoLabel,
                                onClick = { onOpen(item.key) },
                            )
                            .semantics(mergeDescendants = true) {
                                contentDescription = description
                            },
                    ) {
                        AsyncImage(
                            model = item.thumbnailRequest(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (isVideo) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(18.dp)
                                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                                    .padding(2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryStatusItem(
    layout: TimelineLayout?,
    loadState: LoadState,
    mediaAccess: MediaAccess,
    filtered: Boolean,
    permissionPermanentlyDenied: Boolean,
    onRequestMediaAccess: () -> Unit,
    onOpenSystemSettings: (() -> Unit)?,
    onShowAll: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.xxl, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        when {
            mediaAccess == MediaAccess.NONE && permissionPermanentlyDenied && onOpenSystemSettings != null -> {
                StatusTitle(stringResource(R.string.library_permission_denied_title))
                StatusBody(stringResource(R.string.library_permission_denied_body))
                Button(onClick = onOpenSystemSettings) {
                    Text(stringResource(R.string.library_permission_open_settings))
                }
            }

            mediaAccess == MediaAccess.NONE -> {
                StatusTitle(stringResource(R.string.library_permission_title))
                StatusBody(stringResource(R.string.library_permission_body))
                Button(onClick = onRequestMediaAccess) {
                    Text(stringResource(R.string.library_permission_allow))
                }
            }

            loadState is LoadState.Error -> {
                StatusTitle(stringResource(R.string.library_error_title))
                StatusBody(stringResource(R.string.library_error_body))
                Button(onClick = onRetry) {
                    Text(stringResource(R.string.library_retry))
                }
            }

            layout == null || loadState is LoadState.Loading -> LoadingStatus()

            layout.isEmpty -> {
                if (filtered) {
                    StatusTitle(stringResource(R.string.library_empty_filter_title))
                    StatusBody(stringResource(R.string.library_empty_filter_body))
                    TextButton(onClick = onShowAll) {
                        Text(
                            text = stringResource(R.string.library_show_all),
                            style = typography.label,
                            color = colors.accent,
                        )
                    }
                } else {
                    StatusTitle(stringResource(R.string.library_empty_title))
                    StatusBody(stringResource(R.string.library_empty_body))
                }
            }

            // The layout snapshot can arrive a frame before the first paged row.
            else -> LoadingStatus()
        }
    }
}

@Composable
private fun LoadingStatus() {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val loadingLabel = stringResource(R.string.library_loading)
    CircularProgressIndicator(
        color = colors.accent,
        strokeWidth = 2.dp,
        modifier = Modifier
            .size(24.dp)
            .semantics { contentDescription = loadingLabel },
    )
    Text(
        text = loadingLabel,
        style = typography.meta,
        color = colors.inkMuted,
    )
}

@Composable
private fun StatusTitle(text: String) {
    Text(
        text = text,
        style = GalleryTheme.typography.title,
        color = GalleryTheme.colors.ink,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun StatusBody(text: String) {
    Text(
        text = text,
        style = GalleryTheme.typography.body,
        color = GalleryTheme.colors.inkMuted,
        textAlign = TextAlign.Center,
    )
}
