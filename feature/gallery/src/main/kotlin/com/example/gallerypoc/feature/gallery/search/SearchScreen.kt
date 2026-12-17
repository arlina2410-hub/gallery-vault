package com.example.gallerypoc.feature.gallery.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.feature.gallery.R
import com.example.gallerypoc.feature.gallery.components.MediaInfoRow
import com.example.gallerypoc.feature.gallery.library.GalleryBottomBar
import com.example.gallerypoc.feature.gallery.library.GalleryTab
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.time.ZoneId
import java.util.Locale

@Composable
fun SearchRoute(
    viewModel: SearchViewModel,
    onSelectTab: (GalleryTab) -> Unit,
    onOpenMedia: (LocalMediaEntity) -> Unit,
    onShowInLibrary: (LocalMediaEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SearchScreen(
        uiState = uiState,
        onQueryChange = viewModel::onQueryChange,
        onClearQuery = viewModel::clearQuery,
        onSortChange = viewModel::onSortChange,
        onRetry = viewModel::retry,
        onSelectTab = onSelectTab,
        onOpenMedia = onOpenMedia,
        onShowInLibrary = onShowInLibrary,
        modifier = modifier,
    )
}

@Composable
fun SearchScreen(
    uiState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSortChange: (GallerySort) -> Unit,
    onRetry: () -> Unit = {},
    onSelectTab: (GalleryTab) -> Unit,
    onOpenMedia: (LocalMediaEntity) -> Unit,
    onShowInLibrary: (LocalMediaEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val shapes = GalleryTheme.shapes
    val spacing = GalleryTheme.spacing
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val formatter = remember(locale) { TimelineFormatter(locale) }
    val zoneId = remember { ZoneId.systemDefault() }
    val hazeState = remember { HazeState() }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    val bottomInset = with(density) { bottomBarHeightPx.toDp() } + spacing.lg
    val searchingLabel = stringResource(R.string.search_searching)
    val fieldLabel = stringResource(R.string.search_placeholder)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // At 200% font in landscape the title, field and sort chips can outgrow the screen;
        // cap the header and let it scroll internally so results always keep the lower half.
        val headerMaxHeight = maxHeight * 0.55f
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = headerMaxHeight)
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = spacing.lg)
                    .padding(top = spacing.md, bottom = spacing.sm),
            ) {
                Text(
                    text = stringResource(R.string.search_title),
                    style = typography.date,
                    color = colors.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                OutlinedTextField(
                    value = uiState.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = fieldLabel },
                    singleLine = true,
                    textStyle = typography.body,
                    shape = shapes.albumCover,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = typography.body,
                            color = colors.inkMuted,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = colors.inkMuted,
                        )
                    },
                    trailingIcon = if (uiState.query.isNotEmpty()) {
                        {
                            IconButton(onClick = onClearQuery) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.search_clear),
                                    tint = colors.ink,
                                )
                            }
                        }
                    } else {
                        null
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        cursorColor = colors.accent,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.inkMuted,
                        focusedLeadingIconColor = colors.inkMuted,
                        unfocusedLeadingIconColor = colors.inkMuted,
                        focusedTrailingIconColor = colors.ink,
                        unfocusedTrailingIconColor = colors.ink,
                        focusedPlaceholderColor = colors.inkMuted,
                        unfocusedPlaceholderColor = colors.inkMuted,
                    ),
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = stringResource(R.string.search_sort_label),
                    style = typography.meta,
                    color = colors.inkMuted,
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    items(GallerySort.entries, key = { it.name }) { sort ->
                        val isSelected = sort == uiState.sort
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSortChange(sort) },
                            modifier = Modifier.semantics { selected = isSelected },
                            label = {
                                Text(
                                    text = sortLabel(sort),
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(colors.canvas)
                    .hazeSource(hazeState),
            ) {
                when {
                    uiState.query.isBlank() -> SearchPrompt(
                        title = stringResource(R.string.search_empty_title),
                        body = stringResource(R.string.search_empty_body),
                    )

                    !uiState.settled -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = colors.accent,
                            modifier = Modifier
                                .size(36.dp)
                                .semantics { contentDescription = searchingLabel },
                        )
                    }

                    uiState.failed -> SearchPrompt(
                        title = stringResource(R.string.search_error_title),
                        body = stringResource(R.string.search_error_body),
                    ) {
                        Button(onClick = onRetry) {
                            Text(
                                text = stringResource(R.string.search_retry),
                                style = typography.label,
                            )
                        }
                    }

                    uiState.rows.isEmpty() -> SearchPrompt(
                        title = stringResource(R.string.search_no_results_title),
                        body = stringResource(R.string.search_no_results_body),
                    )

                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = spacing.lg,
                            end = spacing.lg,
                            top = spacing.xs,
                            bottom = bottomInset,
                        ),
                    ) {
                        items(
                            items = uiState.rows,
                            key = ::searchItemKey,
                            contentType = { item ->
                                if (item is SearchListItem.Header) "header" else "media"
                            },
                        ) { item ->
                            when (item) {
                                is SearchListItem.Header -> Text(
                                    text = formatter.dayHeader(item.date, uiState.today),
                                    style = typography.section,
                                    color = colors.ink,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = spacing.sm, bottom = spacing.xs)
                                        .semantics { heading() },
                                )

                                is SearchListItem.Media -> MediaInfoRow(
                                    entity = item.entity,
                                    formatter = formatter,
                                    zoneId = zoneId,
                                    onClick = { onOpenMedia(item.entity) },
                                    onShowInLibrary = { onShowInLibrary(item.entity) },
                                )
                            }
                        }
                    }
                }
            }
        }

        GalleryBottomBar(
            selectedTab = GalleryTab.SEARCH,
            onSelectTab = { tab ->
                if (tab != GalleryTab.SEARCH) onSelectTab(tab)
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
private fun SearchPrompt(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = GalleryTheme.colors
    val typography = GalleryTheme.typography
    val spacing = GalleryTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = typography.title,
            color = colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(
            text = body,
            style = typography.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(spacing.xl))
            action()
        }
    }
}

@Composable
private fun sortLabel(sort: GallerySort): String = stringResource(
    when (sort) {
        GallerySort.DATE_TAKEN -> R.string.search_sort_date_taken
        GallerySort.DATE_ADDED -> R.string.search_sort_date_added
        GallerySort.NAME -> R.string.search_sort_name
        GallerySort.SIZE -> R.string.search_sort_size
    },
)

private fun searchItemKey(item: SearchListItem): String = when (item) {
    is SearchListItem.Header -> "search:header:${item.date}"
    is SearchListItem.Media ->
        "search:media:${item.entity.volumeName}:${item.entity.mediaStoreId}"
}
