package com.example.gallerypoc.core.designsystem.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.example.gallerypoc.core.designsystem.R
import com.example.gallerypoc.core.designsystem.glass.GlassSurface
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import dev.chrisbanes.haze.HazeState

/** Slot for a quiet backup status. Empty by default; Phase 1 has no backup UI. */
typealias BackupStatusSlot = @Composable () -> Unit

/**
 * Living Date header: a full-width glass bar with the date as the screen title.
 *
 * [backupStatusSlot] renders nothing by default. When provided, it sits on glass and inherits
 * [GalleryTheme.colors.ink] via `LocalContentColor`; use ink for its text and icons.
 */
@Composable
fun GalleryTopBar(
    title: String,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    backupStatusSlot: BackupStatusSlot = {},
    onOverflowClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        hazeState = hazeState,
        shape = RectangleShape,
        contentPadding = PaddingValues(
            horizontal = spacing.lg,
            vertical = spacing.sm,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = spacing.touchTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
                style = typography.date,
                color = colors.ink,
            )
            backupStatusSlot()
            actions()
            if (onOverflowClick != null) {
                IconButton(
                    onClick = onOverflowClick,
                    modifier = Modifier.size(spacing.touchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.gallery_more_options),
                        tint = colors.ink,
                    )
                }
            }
        }
    }
}
