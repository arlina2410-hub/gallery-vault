package com.example.gallerypoc.feature.gallery.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gallerypoc.core.database.dao.AlbumSummaryRow
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.media.MediaAccess
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.albums.AlbumsViewModel
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferences
import kotlinx.coroutines.launch
import java.util.Locale

/** Hidden albums shown in Settings, ordered by visible name. */
internal object HiddenAlbumsPolicy {
    fun hidden(
        albums: List<AlbumSummaryRow>,
        hiddenBucketIds: Set<String>,
    ): List<AlbumSummaryRow> = albums
        .filter { it.bucketId in hiddenBucketIds }
        .sortedBy { it.bucketName.lowercase(Locale.ROOT) }
}

@Composable
fun SettingsRoute(
    albumsViewModel: AlbumsViewModel,
    preferences: LibraryPreferences,
    reduceTransparency: Boolean,
    mediaAccess: MediaAccess,
    versionName: String,
    onOpenSystemSettings: () -> Unit,
    onOpenDiagnostics: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val albumsState by albumsViewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val hiddenAlbums = remember(albumsState.albums, albumsState.hiddenBucketIds) {
        HiddenAlbumsPolicy.hidden(albumsState.albums, albumsState.hiddenBucketIds)
    }
    SettingsScreen(
        reduceTransparency = reduceTransparency,
        onReduceTransparencyChange = { enabled ->
            scope.launch { preferences.setReduceTransparency(enabled) }
        },
        mediaAccess = mediaAccess,
        onOpenSystemSettings = onOpenSystemSettings,
        hiddenAlbums = hiddenAlbums,
        hiddenAlbumsLoading = albumsState.isLoading,
        hiddenAlbumsFailed = albumsState.loadFailed,
        onShowAlbum = { bucketId -> albumsViewModel.setAlbumHidden(bucketId, false) },
        onRetryHiddenAlbums = albumsViewModel::retry,
        versionName = versionName,
        onOpenDiagnostics = onOpenDiagnostics,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun SettingsScreen(
    reduceTransparency: Boolean,
    onReduceTransparencyChange: (Boolean) -> Unit,
    mediaAccess: MediaAccess,
    onOpenSystemSettings: () -> Unit,
    hiddenAlbums: List<AlbumSummaryRow>,
    hiddenAlbumsLoading: Boolean,
    hiddenAlbumsFailed: Boolean,
    onShowAlbum: (String) -> Unit,
    onRetryHiddenAlbums: () -> Unit,
    versionName: String,
    onOpenDiagnostics: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = spacing.xs, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tint = colors.ink,
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = typography.date,
                color = colors.ink,
                modifier = Modifier.semantics { heading() },
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = spacing.lg),
        ) {
            item(key = "appearance-header") {
                SettingsSectionHeader(stringResource(R.string.settings_appearance))
            }
            item(key = "reduce-transparency") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = spacing.touchTarget)
                        .toggleable(
                            value = reduceTransparency,
                            role = Role.Switch,
                            onValueChange = onReduceTransparencyChange,
                        )
                        .padding(horizontal = spacing.lg, vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_reduce_transparency),
                            style = typography.body,
                            color = colors.ink,
                        )
                        Text(
                            text = stringResource(R.string.settings_reduce_transparency_body),
                            style = typography.meta,
                            color = colors.inkMuted,
                        )
                    }
                    Spacer(modifier = Modifier.width(spacing.md))
                    Switch(
                        checked = reduceTransparency,
                        onCheckedChange = null,
                    )
                }
            }
            item(key = "photo-access-divider") { SettingsDivider() }
            item(key = "photo-access-header") {
                SettingsSectionHeader(stringResource(R.string.settings_photo_access))
            }
            item(key = "photo-access") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg, vertical = spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    val accessText = when (mediaAccess) {
                        MediaAccess.FULL -> stringResource(R.string.settings_photo_access_full)
                        MediaAccess.PARTIAL -> stringResource(R.string.settings_photo_access_partial)
                        MediaAccess.NONE -> stringResource(R.string.settings_photo_access_none)
                    }
                    Text(
                        text = accessText,
                        style = typography.body,
                        color = colors.ink,
                    )
                    TextButton(onClick = onOpenSystemSettings) {
                        Text(
                            text = stringResource(R.string.settings_open_system_settings),
                            style = typography.label,
                            color = colors.accent,
                        )
                    }
                }
            }
            item(key = "hidden-albums-divider") { SettingsDivider() }
            item(key = "hidden-albums-header") {
                SettingsSectionHeader(stringResource(R.string.settings_hidden_albums))
            }
            when {
                hiddenAlbumsLoading -> item(key = "hidden-albums-loading") {
                    HiddenAlbumsLoading()
                }

                hiddenAlbumsFailed -> item(key = "hidden-albums-error") {
                    HiddenAlbumsError(onRetry = onRetryHiddenAlbums)
                }

                hiddenAlbums.isEmpty() -> item(key = "hidden-albums-empty") {
                    Text(
                        text = stringResource(R.string.settings_hidden_albums_empty),
                        style = typography.body,
                        color = colors.inkMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.lg, vertical = spacing.sm),
                    )
                }

                else -> items(hiddenAlbums, key = { it.bucketId }) { album ->
                    HiddenAlbumRow(
                        album = album,
                        onShow = { onShowAlbum(album.bucketId) },
                    )
                }
            }
            item(key = "about-divider") { SettingsDivider() }
            item(key = "about-header") {
                SettingsSectionHeader(stringResource(R.string.settings_about))
            }
            item(key = "version") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg, vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_version),
                        style = typography.body,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = versionName,
                        style = typography.body,
                        color = colors.inkMuted,
                    )
                }
            }
            if (onOpenDiagnostics != null) {
                item(key = "developer-divider") { SettingsDivider() }
                item(key = "developer-header") {
                    SettingsSectionHeader(stringResource(R.string.settings_developer))
                }
                item(key = "developer-diagnostics") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = spacing.touchTarget)
                            .clickable(role = Role.Button, onClick = onOpenDiagnostics)
                            .padding(horizontal = spacing.lg, vertical = spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_developer_diagnostics),
                            style = typography.body,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.settings_open),
                            style = typography.label,
                            color = colors.accent,
                        )
                    }
                }
            }
            item(key = "bottom-safe-area") {
                Spacer(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .height(spacing.lg),
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(text: String) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Text(
        text = text,
        style = typography.section,
        color = colors.ink,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg)
            .padding(top = spacing.lg, bottom = spacing.xs)
            .semantics { heading() },
    )
}

@Composable
private fun SettingsDivider() {
    val spacing = GalleryTheme.spacing
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.xs),
        color = GalleryTheme.colors.inkMuted.copy(alpha = 0.24f),
    )
}

@Composable
private fun HiddenAlbumsLoading() {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val loadingLabel = stringResource(R.string.settings_hidden_albums_loading)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            color = colors.accent,
            strokeWidth = 2.dp,
            modifier = Modifier
                .size(20.dp)
                .semantics { contentDescription = loadingLabel },
        )
        Spacer(modifier = Modifier.width(spacing.sm))
        Text(
            text = loadingLabel,
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun HiddenAlbumsError(onRetry: () -> Unit) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Text(
            text = stringResource(R.string.settings_hidden_albums_error),
            style = typography.body,
            color = colors.inkMuted,
        )
        TextButton(onClick = onRetry) {
            Text(
                text = stringResource(R.string.settings_retry),
                style = typography.label,
                color = colors.accent,
            )
        }
    }
}

@Composable
private fun HiddenAlbumRow(
    album: AlbumSummaryRow,
    onShow: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val displayName = album.bucketName.ifBlank {
        stringResource(R.string.albums_album_fallback)
    }
    val countText = pluralStringResource(
        R.plurals.albums_item_count,
        album.itemCount,
        album.itemCount,
    )
    val showLabel = stringResource(R.string.settings_show_album, displayName)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.lg, end = spacing.xs, top = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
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
        }
        TextButton(
            onClick = onShow,
            modifier = Modifier.semantics { contentDescription = showLabel },
        ) {
            Text(
                text = stringResource(R.string.settings_show),
                style = typography.label,
                color = colors.accent,
            )
        }
    }
}
