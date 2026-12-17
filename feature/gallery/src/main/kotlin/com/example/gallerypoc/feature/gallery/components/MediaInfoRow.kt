package com.example.gallerypoc.feature.gallery.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.model.MediaType
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.thumbnails.thumbnailRequest
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import java.time.ZoneId

/**
 * Album-detail and search-result row: thumbnail, name, album/date meta and a "Show in Library"
 * overflow action. Text wraps at 200% font without clamping; the row and its menu are 48 dp+
 * targets with separate semantics so TalkBack can reach both the item and its actions.
 */
@Composable
fun MediaInfoRow(
    entity: LocalMediaEntity,
    formatter: TimelineFormatter,
    zoneId: ZoneId,
    onClick: () -> Unit,
    onShowInLibrary: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val shapes = GalleryTheme.shapes
    val isVideo = entity.mediaType == MediaType.VIDEO
    val duration = formatter.videoDuration(entity.durationMs)
    val dateTime = formatter.tileDateTime(entity.sortTimeMs, zoneId)
    val name = entity.displayName.ifBlank { stringResource(R.string.library_untitled) }
    val typeLabel = stringResource(
        if (isVideo) R.string.media_video_type else R.string.media_photo_type,
    )
    val openLabel = stringResource(
        if (isVideo) R.string.library_open_video else R.string.library_open_photo,
    )
    val favoriteState = stringResource(R.string.library_favorite).takeIf { entity.isFavorite }
    val meta = listOfNotNull(
        entity.bucketName.takeIf { it.isNotBlank() },
        dateTime,
        duration,
    ).joinToString(" · ")
    val moreLabel = stringResource(R.string.search_item_more_actions, name)
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 64.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = openLabel,
                    onClick = onClick,
                )
                .semantics(mergeDescendants = true) {
                    if (favoriteState != null) stateDescription = favoriteState
                }
                .padding(vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(shapes.albumCover)
                    .background(colors.surface),
            ) {
                AsyncImage(
                    model = entity.thumbnailRequest(),
                    contentDescription = typeLabel,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isVideo) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(spacing.xxs)
                            .size(20.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = spacing.md),
            ) {
                Text(
                    text = name,
                    style = typography.body,
                    color = colors.ink,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = typography.meta,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(top = spacing.xxs),
                    )
                }
            }
        }
        if (onShowInLibrary != null) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = moreLabel,
                        tint = colors.ink,
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.library_show_in_library),
                                style = typography.body,
                                color = colors.ink,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onShowInLibrary()
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.List,
                                contentDescription = null,
                                tint = colors.ink,
                            )
                        },
                    )
                }
            }
        }
    }
}
