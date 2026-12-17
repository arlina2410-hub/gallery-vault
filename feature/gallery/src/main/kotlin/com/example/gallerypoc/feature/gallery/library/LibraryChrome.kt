package com.example.gallerypoc.feature.gallery.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.designsystem.glass.GlassSurface
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.timeline.ColumnCounts
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import dev.chrisbanes.haze.HazeState

@Composable
internal fun LibraryHeader(
    dateText: String,
    dateScale: Float,
    hazeState: HazeState,
    columns: Int,
    onDateClick: () -> Unit,
    onColumnsChange: (Int) -> Unit,
    onJumpToMonth: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    onMeasured: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val motion = GalleryTheme.motion
    val startOrigin = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else 0f
    var menuExpanded by remember { mutableStateOf(false) }
    val jumpLabel = stringResource(R.string.library_jump_to_month)
    val moreLabel = stringResource(R.string.library_more_options)
    val gridSizeLabel = stringResource(R.string.library_columns_label)

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged(onMeasured),
        hazeState = hazeState,
        shape = androidx.compose.ui.graphics.RectangleShape,
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = spacing.sm),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = spacing.touchTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = spacing.touchTarget)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = jumpLabel,
                        onClick = onDateClick,
                    )
                    .semantics { heading() }
                    .padding(vertical = spacing.xs),
                contentAlignment = Alignment.CenterStart,
            ) {
                AnimatedContent(
                    targetState = dateText,
                    transitionSpec = {
                        val slide = tween<androidx.compose.ui.unit.IntOffset>(
                            durationMillis = motion.fade.durationMillis,
                        )
                        (fadeIn(animationSpec = motion.fade) + slideInVertically(animationSpec = slide) { height -> height / 3 }) togetherWith
                            (fadeOut(animationSpec = motion.fade) + slideOutVertically(animationSpec = slide) { height -> -height / 3 })
                    },
                    label = "livingDate",
                ) { text ->
                    Text(
                        text = text,
                        style = typography.date,
                        color = colors.ink,
                        modifier = Modifier.graphicsLayer {
                            scaleX = dateScale
                            scaleY = dateScale
                            transformOrigin = TransformOrigin(startOrigin, 0.5f)
                        },
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = moreLabel,
                        tint = colors.ink,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    Text(
                        text = gridSizeLabel,
                        style = typography.meta,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.sm),
                    )
                    for (count in ColumnCounts.ALLOWED) {
                        DropdownMenuItem(
                            modifier = Modifier.semantics { selected = count == columns },
                            text = {
                                Text(
                                    text = stringResource(R.string.library_columns_option, count),
                                    style = typography.body,
                                    color = colors.ink,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onColumnsChange(count)
                            },
                            leadingIcon = if (count == columns) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = colors.ink,
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = spacing.xs),
                        color = colors.inkMuted.copy(alpha = 0.24f),
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = jumpLabel,
                                style = typography.body,
                                color = colors.ink,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onJumpToMonth()
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.DateRange,
                                contentDescription = null,
                                tint = colors.ink,
                            )
                        },
                    )
                    if (onOpenSettings != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.library_settings),
                                    style = typography.body,
                                    color = colors.ink,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenSettings()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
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
}

@Composable
internal fun LibraryFilterChips(
    selected: TimelineFilter,
    onSelect: (TimelineFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        items(items = TimelineFilter.entries, key = { it.name }) { filter ->
            val isSelected = filter == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(filter) },
                modifier = Modifier.semantics { this.selected = isSelected },
                label = {
                    Text(
                        text = filterLabel(filter),
                        style = typography.label,
                    )
                },
                leadingIcon = if (isSelected) {
                    {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                } else {
                    null
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.surface,
                    labelColor = colors.ink,
                    iconColor = colors.ink,
                    selectedContainerColor = colors.accent.copy(alpha = 0.18f),
                    selectedLabelColor = colors.ink,
                    selectedLeadingIconColor = colors.ink,
                ),
            )
        }
    }
}

@Composable
internal fun PartialAccessBanner(
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.xs),
        color = colors.surface,
        shape = GalleryTheme.shapes.albumCover,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.library_partial_title),
                    style = typography.label,
                    color = colors.ink,
                )
                Text(
                    text = stringResource(R.string.library_partial_body),
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
            TextButton(onClick = onManage) {
                Text(
                    text = stringResource(R.string.library_partial_manage),
                    style = typography.label,
                    color = colors.accent,
                )
            }
        }
    }
}

/** Bottom destinations shared by Library, Albums and Search. */
enum class GalleryTab { LIBRARY, ALBUMS, SEARCH }

@Composable
internal fun GalleryBottomBar(
    selectedTab: GalleryTab,
    onSelectTab: (GalleryTab) -> Unit,
    hazeState: HazeState?,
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
        hazeState = hazeState,
        shape = GalleryTheme.shapes.floatingBar,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomDestination(
                icon = Icons.Filled.DateRange,
                label = stringResource(R.string.library_bottom_library),
                isSelected = selectedTab == GalleryTab.LIBRARY,
                onClick = { onSelectTab(GalleryTab.LIBRARY) },
            )
            BottomDestination(
                icon = Icons.AutoMirrored.Filled.List,
                label = stringResource(R.string.library_bottom_albums),
                isSelected = selectedTab == GalleryTab.ALBUMS,
                onClick = { onSelectTab(GalleryTab.ALBUMS) },
            )
            BottomDestination(
                icon = Icons.Filled.Search,
                label = stringResource(R.string.library_bottom_search),
                isSelected = selectedTab == GalleryTab.SEARCH,
                onClick = { onSelectTab(GalleryTab.SEARCH) },
            )
        }
    }
}

@Composable
private fun RowScope.BottomDestination(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    val stacked = LocalDensity.current.fontScale >= STACKED_FONT_SCALE
    // PHASE1 §2 allows only ink text and icons on glass; ink stays above 4.5:1 over the worst
    // backdrop in both themes, while inkMuted falls to ~3.5:1 (light) and ~4.1:1 (dark).
    val contentColor = colors.ink

    Column(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clickable(
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                this.selected = isSelected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .background(
                    color = if (isSelected) colors.accent.copy(alpha = 0.16f) else Color.Transparent,
                    shape = GalleryTheme.shapes.floatingBar,
                )
                .padding(
                    horizontal = if (stacked) spacing.sm else spacing.md,
                    vertical = spacing.xs,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (stacked) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = label,
                        style = typography.micro,
                        color = contentColor,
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
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = label,
                        style = typography.micro,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        // Presence of the indicator, not color alone, marks the selected destination.
        Box(
            modifier = Modifier
                .padding(top = spacing.xxs)
                .size(width = 16.dp, height = 2.dp)
                .background(
                    color = if (isSelected) colors.accent else Color.Transparent,
                    shape = GalleryTheme.shapes.floatingBar,
                ),
        )
    }
}

private const val STACKED_FONT_SCALE: Float = 1.3f

@Composable
private fun filterLabel(filter: TimelineFilter): String = stringResource(
    when (filter) {
        TimelineFilter.ALL -> R.string.library_filter_all
        TimelineFilter.CAMERA -> R.string.library_filter_camera
        TimelineFilter.VIDEOS -> R.string.library_filter_videos
        TimelineFilter.FAVORITES -> R.string.library_filter_favorites
        TimelineFilter.SCREENSHOTS -> R.string.library_filter_screenshots
        TimelineFilter.DOWNLOADS -> R.string.library_filter_downloads
    },
)
