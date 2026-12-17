package com.example.gallerypoc.feature.gallery.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.designsystem.glass.GlassSurface
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.feature.gallery.R
import dev.chrisbanes.haze.HazeState

/** Floating glass top bar shown while Library multi-select is active. */
@Composable
internal fun SelectionTopBar(
    count: Int,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
    onMeasured: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val clearLabel = stringResource(R.string.library_selection_clear)
    val countText = pluralStringResource(R.plurals.library_selection_count, count, count)
    val selectAllLabel = stringResource(R.string.library_selection_select_all)

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged(onMeasured),
        shape = RectangleShape,
        contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = spacing.touchTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = clearLabel,
                    tint = colors.ink,
                )
            }
            Text(
                text = countText,
                style = typography.title,
                color = colors.ink,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = spacing.xs)
                    .semantics { heading() },
            )
            TextButton(onClick = onSelectAll) {
                Text(
                    text = selectAllLabel,
                    style = typography.label,
                    color = colors.ink,
                )
            }
        }
    }
}

/** Floating glass bottom action bar replacing the tab bar while selecting. */
@Composable
internal fun SelectionActionBar(
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
    onMeasured: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GalleryTheme.spacing
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged(onMeasured)
            .navigationBarsPadding()
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        shape = GalleryTheme.shapes.floatingBar,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionAction(
                icon = Icons.Filled.Share,
                label = stringResource(R.string.library_selection_share),
                onClick = onShare,
            )
            SelectionAction(
                icon = Icons.Filled.Favorite,
                label = stringResource(R.string.library_selection_favorite),
                onClick = onFavorite,
            )
            SelectionAction(
                icon = Icons.Filled.Delete,
                label = stringResource(R.string.library_selection_delete),
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun RowScope.SelectionAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val stacked = LocalDensity.current.fontScale >= 1.3f

    Column(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = spacing.xs, vertical = spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Ink only on glass keeps contrast above 4.5:1 in both themes (PHASE1 §2).
        if (stacked) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    style = typography.micro,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    style = typography.label,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
