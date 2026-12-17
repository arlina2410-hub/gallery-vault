package com.example.gallerypoc.feature.gallery.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.example.gallerypoc.core.database.dao.AlbumSummaryRow
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.components.MediaInfoRow
import com.example.gallerypoc.feature.gallery.library.GalleryBottomBar
import com.example.gallerypoc.feature.gallery.library.GalleryTab
import com.example.gallerypoc.feature.gallery.thumbnails.MediaThumbnailRequest
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.time.ZoneId
import java.util.Locale

@Composable
fun AlbumsRoute(
    viewModel: AlbumsViewModel,
    onSelectTab: (GalleryTab) -> Unit,
    onOpenMedia: (LocalMediaEntity) -> Unit,
    onShowInLibrary: (LocalMediaEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    AlbumsScreen(
        uiState = uiState,
        onOpenAlbum = viewModel::openAlbum,
        onCloseAlbum = viewModel::closeAlbum,
        onSetAlbumHidden = viewModel::setAlbumHidden,
        onRetry = viewModel::retry,
        onSelectTab = onSelectTab,
        onOpenMedia = onOpenMedia,
        onShowInLibrary = onShowInLibrary,
        modifier = modifier,
    )
}

@Composable
fun AlbumsScreen(
    uiState: AlbumsUiState,
    onOpenAlbum: (String) -> Unit,
    onCloseAlbum: () -> Unit,
    onSetAlbumHidden: (bucketId: String, hidden: Boolean) -> Unit,
    onRetry: () -> Unit = {},
    onSelectTab: (GalleryTab) -> Unit,
    onOpenMedia: (LocalMediaEntity) -> Unit,
    onShowInLibrary: (LocalMediaEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val spacing = GalleryTheme.spacing
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val formatter = remember(locale) { TimelineFormatter(locale) }
    val zoneId = remember { ZoneId.systemDefault() }
    val hazeState = remember { HazeState() }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    val bottomInset = with(density) { bottomBarHeightPx.toDp() } + spacing.lg
    val openBucketId = uiState.openBucketId

    BackHandler(enabled = openBucketId != null) { onCloseAlbum() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        if (openBucketId == null) {
            AlbumsList(
                albums = uiState.albums,
                hiddenBucketIds = uiState.hiddenBucketIds,
                isLoading = uiState.isLoading,
                loadFailed = uiState.loadFailed,
                bottomInset = bottomInset,
                hazeState = hazeState,
                onOpenAlbum = onOpenAlbum,
                onSetAlbumHidden = onSetAlbumHidden,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val album = uiState.albums.firstOrNull { it.bucketId == openBucketId }
            AlbumDetail(
                album = album,
                hidden = openBucketId in uiState.hiddenBucketIds,
                media = uiState.openAlbumMedia,
                formatter = formatter,
                zoneId = zoneId,
                bottomInset = bottomInset,
                hazeState = hazeState,
                onCloseAlbum = onCloseAlbum,
                onOpenMedia = onOpenMedia,
                onShowInLibrary = onShowInLibrary,
                modifier = Modifier.fillMaxSize(),
            )
        }

        GalleryBottomBar(
            selectedTab = GalleryTab.ALBUMS,
            onSelectTab = { tab ->
                when (tab) {
                    GalleryTab.ALBUMS -> if (openBucketId != null) onCloseAlbum()
                    GalleryTab.LIBRARY, GalleryTab.SEARCH -> {
                        if (openBucketId != null) onCloseAlbum()
                        onSelectTab(tab)
                    }
                }
            },
            hazeState = hazeState,
            onMeasured = { size -> bottomBarHeightPx = size.height },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(1f),
        )
    }
}

@Composable
private fun AlbumsList(
    albums: List<AlbumSummaryRow>,
    hiddenBucketIds: Set<String>,
    isLoading: Boolean,
    loadFailed: Boolean,
    bottomInset: Dp,
    hazeState: HazeState,
    onOpenAlbum: (String) -> Unit,
    onSetAlbumHidden: (String, Boolean) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    Column(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = spacing.lg)
                .padding(top = spacing.md, bottom = spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.albums_title),
                style = typography.date,
                color = colors.ink,
                modifier = Modifier.semantics { heading() },
            )
        }
        when {
            albums.isEmpty() && isLoading -> AlbumsLoading(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            albums.isEmpty() && loadFailed -> AlbumsError(
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            albums.isEmpty() -> AlbumsEmpty(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            else -> {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .hazeSource(hazeState),
                contentPadding = PaddingValues(
                    start = spacing.lg,
                    end = spacing.lg,
                    top = spacing.xs,
                    bottom = bottomInset,
                ),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                gridItems(albums, key = { it.bucketId }) { album ->
                    AlbumTile(
                        album = album,
                        hidden = album.bucketId in hiddenBucketIds,
                        onOpen = { onOpenAlbum(album.bucketId) },
                        onSetHidden = { hidden -> onSetAlbumHidden(album.bucketId, hidden) },
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun AlbumsLoading(modifier: Modifier = Modifier) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val loadingLabel = stringResource(R.string.albums_loading)
    Column(
        modifier = modifier.padding(horizontal = spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = colors.accent,
            strokeWidth = 2.dp,
            modifier = Modifier
                .size(32.dp)
                .semantics { contentDescription = loadingLabel },
        )
        Spacer(modifier = Modifier.height(spacing.lg))
        Text(
            text = loadingLabel,
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun AlbumsError(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Column(
        modifier = modifier.padding(horizontal = spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.albums_error_title),
            style = typography.title,
            color = colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.albums_error_body),
            style = typography.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.xl))
        Button(onClick = onRetry) {
            Text(
                text = stringResource(R.string.albums_retry),
                style = typography.label,
            )
        }
    }
}

@Composable
private fun AlbumsEmpty(modifier: Modifier = Modifier) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Column(
        modifier = modifier.padding(horizontal = spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.albums_empty_title),
            style = typography.title,
            color = colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.albums_empty_body),
            style = typography.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AlbumTile(
    album: AlbumSummaryRow,
    hidden: Boolean,
    onOpen: () -> Unit,
    onSetHidden: (Boolean) -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val shapes = GalleryTheme.shapes
    val displayName = album.bucketName.ifBlank { stringResource(R.string.albums_album_fallback) }
    val countText = pluralStringResource(R.plurals.albums_item_count, album.itemCount, album.itemCount)
    val hiddenLabel = stringResource(R.string.albums_hidden_badge)
    val openLabel = stringResource(R.string.albums_open_label, displayName)
    val coverRequest = album.coverRequest()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
    ) {
        // Cover and labels form one focusable "open album" target; the overflow is a sibling.
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    role = Role.Button,
                    onClickLabel = openLabel,
                    onClick = onOpen,
                )
                .semantics(mergeDescendants = true) {
                    if (hidden) stateDescription = hiddenLabel
                }
                .padding(bottom = spacing.xs),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(shapes.albumCover)
                    .background(colors.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.DateRange,
                        contentDescription = null,
                        tint = colors.inkMuted,
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.sm))
            Text(
                text = displayName,
                style = typography.body,
                color = colors.ink,
            )
            Text(
                text = countText,
                style = typography.meta,
                color = colors.inkMuted,
            )
            if (hidden) {
                Text(
                    text = hiddenLabel,
                    style = typography.micro,
                    color = colors.inkMuted,
                )
            }
        }
        AlbumOverflowMenu(
            displayName = displayName,
            hidden = hidden,
            onSetHidden = onSetHidden,
        )
    }
}

@Composable
private fun AlbumOverflowMenu(
    displayName: String,
    hidden: Boolean,
    onSetHidden: (Boolean) -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.albums_album_options, displayName),
                tint = colors.ink,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(
                            if (hidden) R.string.albums_show_action
                            else R.string.albums_hide_action,
                        ),
                        style = typography.body,
                        color = colors.ink,
                    )
                },
                onClick = {
                    expanded = false
                    onSetHidden(!hidden)
                },
            )
        }
    }
}

@Composable
private fun AlbumDetail(
    album: AlbumSummaryRow?,
    hidden: Boolean,
    media: List<LocalMediaEntity>,
    formatter: TimelineFormatter,
    zoneId: ZoneId,
    bottomInset: Dp,
    hazeState: HazeState,
    onCloseAlbum: () -> Unit,
    onOpenMedia: (LocalMediaEntity) -> Unit,
    onShowInLibrary: (LocalMediaEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val displayName = album?.bucketName?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.albums_album_fallback)
    val count = album?.itemCount ?: media.size
    val countText = pluralStringResource(R.plurals.albums_item_count, count, count)
    val hiddenLabel = stringResource(R.string.albums_hidden_badge)
    val subtitle = if (hidden) "$countText · $hiddenLabel" else countText

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = spacing.xs)
                .padding(top = spacing.sm, bottom = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCloseAlbum) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.albums_back),
                    tint = colors.ink,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = spacing.md),
            ) {
                Text(
                    text = displayName,
                    style = typography.title,
                    color = colors.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = subtitle,
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
        if (media.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = spacing.xl),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.albums_detail_empty),
                    style = typography.body,
                    color = colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .hazeSource(hazeState),
                contentPadding = PaddingValues(
                    start = spacing.lg,
                    end = spacing.lg,
                    top = spacing.xs,
                    bottom = bottomInset,
                ),
            ) {
                items(
                    items = media,
                    key = { entity -> "${entity.volumeName}:${entity.mediaStoreId}" },
                ) { entity ->
                    MediaInfoRow(
                        entity = entity,
                        formatter = formatter,
                        zoneId = zoneId,
                        onClick = { onOpenMedia(entity) },
                        onShowInLibrary = { onShowInLibrary(entity) },
                    )
                }
            }
        }
    }
}

private fun AlbumSummaryRow.coverRequest(): MediaThumbnailRequest? {
    val volume = coverVolumeName ?: return null
    val id = coverMediaStoreId ?: return null
    val uri = coverContentUri ?: return null
    return MediaThumbnailRequest(
        volumeName = volume,
        mediaStoreId = id,
        contentUri = uri,
        generationModified = coverGenerationModified ?: 0L,
        dateModifiedSec = coverDateModifiedSec ?: 0L,
    )
}
