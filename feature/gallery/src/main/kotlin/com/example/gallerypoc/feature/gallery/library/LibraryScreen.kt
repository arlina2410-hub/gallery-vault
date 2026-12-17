package com.example.gallerypoc.feature.gallery.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.gallerypoc.core.designsystem.theme.GalleryTheme
import com.example.gallerypoc.core.media.MediaAccess
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.viewer.ViewerLaunch
import com.example.gallerypoc.feature.gallery.viewer.mediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFormatter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayout
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutEntry
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutMode
import com.example.gallerypoc.feature.gallery.timeline.TimelineRow
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.roundToInt

/** Number of non-paged rows that always sit before the timeline. Kept constant so keys stay stable. */
internal const val LIBRARY_STATIC_ITEM_COUNT: Int = 4

private object StaticKeys {
    const val FILTERS = "library:static:filters"
    const val ACCESS = "library:static:access"
    const val ON_THIS_DAY = "library:static:on-this-day"
    const val STATUS = "library:static:status"

    const val FILTERS_TYPE = "library_static_filters"
    const val ACCESS_TYPE = "library_static_access"
    const val ON_THIS_DAY_TYPE = "library_static_on_this_day"
    const val STATUS_TYPE = "library_static_status"
}

@Composable
fun LibraryRoute(
    viewModel: LibraryViewModel,
    mediaAccess: MediaAccess,
    onRequestMediaAccess: () -> Unit,
    onOpenMedia: (ViewerLaunch) -> Unit,
    sharedTileModifier: @Composable (MediaKey) -> Modifier = { Modifier },
    onOpenAlbums: (() -> Unit)? = null,
    onOpenSearch: (() -> Unit)? = null,
    onOpenDiagnostics: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val restoreAnchor by viewModel.restoreAnchor.collectAsStateWithLifecycle()
    val items = viewModel.pagingData.collectAsLazyPagingItems()

    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose {}
    }

    val layoutMode = TimelineLayoutMode.forColumns(uiState.columns)
    LibraryScreen(
        uiState = uiState,
        items = items,
        restoreAnchor = restoreAnchor,
        mediaAccess = mediaAccess,
        onFilterChange = viewModel::setFilter,
        onColumnsChange = viewModel::setColumnCount,
        onDismissOnThisDay = viewModel::dismissOnThisDay,
        onSaveAnchor = viewModel::saveScrollAnchor,
        onConsumeRestoreAnchor = viewModel::consumeRestoreAnchor,
        onRequestMediaAccess = onRequestMediaAccess,
        onOpenMedia = { key ->
            onOpenMedia(
                ViewerLaunch(
                    key = key,
                    filter = uiState.filter,
                    hiddenBucketIds = uiState.hiddenBucketIds,
                    layoutMode = layoutMode,
                    today = uiState.today,
                ),
            )
        },
        sharedTileModifier = sharedTileModifier,
        onOpenAlbums = onOpenAlbums,
        onOpenSearch = onOpenSearch,
        onOpenDiagnostics = onOpenDiagnostics,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    items: LazyPagingItems<TimelineRow>,
    restoreAnchor: ScrollAnchor?,
    mediaAccess: MediaAccess,
    onFilterChange: (TimelineFilter) -> Unit,
    onColumnsChange: (Int) -> Unit,
    onDismissOnThisDay: () -> Unit,
    onSaveAnchor: (String?, Int) -> Unit,
    onConsumeRestoreAnchor: () -> Unit,
    onRequestMediaAccess: () -> Unit,
    onOpenMedia: (MediaKey) -> Unit,
    onOpenAlbums: (() -> Unit)?,
    onOpenSearch: (() -> Unit)?,
    onOpenDiagnostics: (() -> Unit)?,
    sharedTileModifier: @Composable (MediaKey) -> Modifier = { Modifier },
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val spacing = GalleryTheme.spacing
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val formatter = remember(locale) { TimelineFormatter(locale) }
    val zoneId = remember { ZoneId.systemDefault() }
    val gridState = rememberLazyGridState()
    val hazeState = remember { HazeState() }
    val latestColumns = rememberUpdatedState(uiState.columns)

    var headerHeightPx by remember { mutableIntStateOf(0) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    val headerHeight = with(density) { headerHeightPx.toDp() }
    val bottomBarHeight = with(density) { bottomBarHeightPx.toDp() }
    val gridBottomPadding = bottomBarHeight + spacing.sm

    var showMonthSheet by remember { mutableStateOf(false) }
    var scrubProgress by remember { mutableStateOf<Float?>(null) }
    var scrubRow by remember { mutableStateOf<Int?>(null) }
    var lastScrubRow by remember { mutableStateOf<Int?>(null) }
    var pendingPinchAnchor by remember { mutableStateOf<PendingPinchAnchor?>(null) }

    val layout = uiState.layout
    val mode = TimelineLayoutMode.forColumns(uiState.columns)
    val visiblePagingIndex = (gridState.firstVisibleItemIndex - LIBRARY_STATIC_ITEM_COUNT)
        .coerceAtLeast(0)
    val visibleDate = layout?.dateForRow(visiblePagingIndex)
    val scrubDate = scrubRow?.let { row -> layout?.dateForRow(row) }
    val livingDate = scrubDate ?: visibleDate ?: uiState.today
    val livingDateText = if (layout == null || layout.isEmpty) {
        formatter.livingDate(uiState.today, uiState.today, mode)
    } else {
        formatter.livingDate(livingDate, uiState.today, mode)
    }
    val dateScale by animateFloatAsState(
        targetValue = if (scrubProgress != null) 1.08f else 1f,
        animationSpec = GalleryTheme.motion.fade,
        label = "livingDateScale",
    )
    val progress = scrubProgress
        ?: layout?.progressForRow(visiblePagingIndex)
        ?: 0f
    val actionRow = scrubRow ?: visiblePagingIndex
    val previousMonthRow = layout?.adjacentMonthRow(actionRow, forward = false)
    val nextMonthRow = layout?.adjacentMonthRow(actionRow, forward = true)
    val onThisDay = uiState.onThisDay
    val showOnThisDay = !onThisDay.isEmpty &&
        uiState.dismissedOnThisDayDate != uiState.today.toString()
    val showContent = layout?.isEmpty == false && items.itemCount > 0

    LaunchedEffect(layout, restoreAnchor, items.itemCount) {
        val anchor = restoreAnchor ?: return@LaunchedEffect
        val targetLayout = layout ?: return@LaunchedEffect
        // Wait for the first page so the grid has the placeholder count needed for a deep jump.
        if (items.itemCount == 0) return@LaunchedEffect
        val row = targetLayout.indexOfKey(anchor.key)
        if (row != null) {
            gridState.scrollToItem(LIBRARY_STATIC_ITEM_COUNT + row, anchor.offsetPx)
        }
        onConsumeRestoreAnchor()
    }

    LaunchedEffect(gridState, layout) {
        val targetLayout = layout ?: return@LaunchedEffect
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .conflate()
            .collectLatest { (gridIndex, offset) ->
                delay(250)
                if (gridIndex < LIBRARY_STATIC_ITEM_COUNT) {
                    onSaveAnchor(null, 0)
                } else {
                    val pagingIndex = gridIndex - LIBRARY_STATIC_ITEM_COUNT
                    targetLayout.entryAt(pagingIndex)?.key?.stableId?.let { key ->
                        onSaveAnchor(key, offset)
                    }
                }
            }
    }

    // Keyed only by the grid state: a layout change (filter or columns) must not dispose this
    // effect and save an anchor from the previous paging generation. The latest values are read
    // only when the screen really leaves composition.
    val latestLayout by rememberUpdatedState(layout)
    val latestOnSaveAnchor by rememberUpdatedState(onSaveAnchor)
    DisposableEffect(gridState) {
        onDispose {
            val targetLayout = latestLayout ?: return@onDispose
            val gridIndex = gridState.firstVisibleItemIndex
            if (gridIndex < LIBRARY_STATIC_ITEM_COUNT) {
                latestOnSaveAnchor(null, 0)
            } else {
                val pagingIndex = gridIndex - LIBRARY_STATIC_ITEM_COUNT
                targetLayout.entryAt(pagingIndex)?.key?.stableId?.let { key ->
                    latestOnSaveAnchor(key, gridState.firstVisibleItemScrollOffset)
                }
            }
        }
    }

    LaunchedEffect(pendingPinchAnchor, uiState.columns) {
        val pending = pendingPinchAnchor ?: return@LaunchedEffect
        if (pending.columns != uiState.columns) return@LaunchedEffect
        val target = LIBRARY_STATIC_ITEM_COUNT + pending.rowIndex
        gridState.scrollToItem(
            index = target,
            scrollOffset = (pending.withinItemPx - pending.centroidYPx).roundToInt(),
        )
        pendingPinchAnchor = null
    }

    fun applyScrub(value: Float) {
        scrubProgress = value
        val targetLayout = layout ?: return
        val row = targetLayout.rowForProgress(value) ?: return
        val previous = lastScrubRow
        if (previous != null && targetLayout.monthBoundaryCrossed(previous, row)) {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
        lastScrubRow = row
        scrubRow = row
        gridState.requestScrollToItem(LIBRARY_STATIC_ITEM_COUNT + row)
    }

    fun jumpToRow(row: Int) {
        gridState.requestScrollToItem(LIBRARY_STATIC_ITEM_COUNT + row)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // Header is composed before the grid so TalkBack reaches the date and Jump to month first;
        // zIndex keeps it drawn above the scrolling content.
        LibraryHeader(
            dateText = livingDateText,
            dateScale = dateScale,
            hazeState = hazeState,
            columns = uiState.columns,
            onDateClick = { showMonthSheet = true },
            onColumnsChange = onColumnsChange,
            onJumpToMonth = { showMonthSheet = true },
            onOpenDiagnostics = onOpenDiagnostics,
            onMeasured = { size -> headerHeightPx = size.height },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(1f),
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(uiState.columns),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .pinchToColumns(
                    columns = { latestColumns.value },
                    gridState = gridState,
                    staticItemCount = LIBRARY_STATIC_ITEM_COUNT,
                    onStep = { result ->
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        pendingPinchAnchor = PendingPinchAnchor(
                            rowIndex = result.anchor.rowIndex,
                            withinItemPx = result.anchor.withinItemPx,
                            centroidYPx = result.anchor.centroidYPx,
                            columns = result.columns,
                        )
                        onColumnsChange(result.columns)
                    },
                )
                .hazeSource(hazeState),
            contentPadding = PaddingValues(
                top = headerHeight + spacing.xs,
                bottom = gridBottomPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(spacing.gridGutter),
            verticalArrangement = Arrangement.spacedBy(spacing.gridGutter),
        ) {
            item(
                key = StaticKeys.FILTERS,
                span = { GridItemSpan(maxLineSpan) },
                contentType = StaticKeys.FILTERS_TYPE,
            ) {
                LibraryFilterChips(
                    selected = uiState.filter,
                    onSelect = { filter ->
                        if (filter != uiState.filter) {
                            // A different filter is a different list: return to the top instead of
                            // leaving the grid at an index that may now be a placeholder.
                            onFilterChange(filter)
                            scope.launch { gridState.scrollToItem(0) }
                        }
                    },
                )
            }
            item(
                key = StaticKeys.ACCESS,
                span = { GridItemSpan(maxLineSpan) },
                contentType = StaticKeys.ACCESS_TYPE,
            ) {
                if (mediaAccess == MediaAccess.PARTIAL) {
                    PartialAccessBanner(onManage = onRequestMediaAccess)
                }
            }
            item(
                key = StaticKeys.ON_THIS_DAY,
                span = { GridItemSpan(maxLineSpan) },
                contentType = StaticKeys.ON_THIS_DAY_TYPE,
            ) {
                if (showOnThisDay) {
                    OnThisDayRow(
                        memories = onThisDay,
                        formatter = formatter,
                        zoneId = zoneId,
                        onOpen = onOpenMedia,
                        onDismiss = onDismissOnThisDay,
                    )
                }
            }
            item(
                key = StaticKeys.STATUS,
                span = { GridItemSpan(maxLineSpan) },
                contentType = StaticKeys.STATUS_TYPE,
            ) {
                if (!showContent) {
                    LibraryStatusItem(
                        layout = layout,
                        loadState = items.loadState.refresh,
                        mediaAccess = mediaAccess,
                        filtered = uiState.filter != TimelineFilter.ALL,
                        onRequestMediaAccess = onRequestMediaAccess,
                        onShowAll = { onFilterChange(TimelineFilter.ALL) },
                        onRetry = { items.retry() },
                    )
                }
            }
            items(
                count = items.itemCount,
                key = { index -> pagingKey(layout, items, index) },
                span = { index -> pagingSpan(layout, index) },
                contentType = { index -> pagingContentType(layout, items, index) },
            ) { index ->
                when (val row = items[index]) {
                    is TimelineRow.Header -> {
                        if (row.isMonthHeader) {
                            MonthHeaderRow(header = row, formatter = formatter)
                        } else {
                            DayHeaderRow(header = row, formatter = formatter, today = uiState.today)
                        }
                    }

                    is TimelineRow.Media -> MediaTile(
                        row = row,
                        formatter = formatter,
                        zoneId = zoneId,
                        onClick = { onOpenMedia(row.key) },
                        modifier = Modifier
                            .animateItem()
                            .then(sharedTileModifier(row.entity.mediaKey)),
                    )

                    null -> {
                        if (layout?.entryAt(index) is TimelineLayoutEntry.Header) {
                            HeaderPlaceholder()
                        } else {
                            MediaPlaceholder()
                        }
                    }
                }
            }
        }

        ScrubThumb(
            progress = progress,
            dateText = formatter.scrubBubble(livingDate, mode),
            isScrubbing = scrubProgress != null,
            onScrub = ::applyScrub,
            onScrubStart = { lastScrubRow = scrubRow ?: visiblePagingIndex },
            onScrubEnd = {
                scrubProgress = null
                scrubRow = null
                lastScrubRow = null
            },
            onJumpToMonth = { showMonthSheet = true },
            onPreviousMonth = previousMonthRow?.let { row -> { jumpToRow(row) } },
            onNextMonth = nextMonthRow?.let { row -> { jumpToRow(row) } },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .zIndex(1f)
                .padding(top = headerHeight, bottom = gridBottomPadding)
                .width(48.dp),
        )

        LibraryBottomBar(
            hazeState = hazeState,
            onAlbumsClick = onOpenAlbums,
            onSearchClick = onOpenSearch,
            onMeasured = { size -> bottomBarHeightPx = size.height },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(1f),
        )
    }

    if (showMonthSheet && layout != null && !layout.isEmpty) {
        JumpToMonthSheet(
            months = layout.monthSections,
            currentMonth = layout.yearMonthForRow(visiblePagingIndex),
            formatter = formatter,
            onMonthSelected = { section ->
                showMonthSheet = false
                scope.launch {
                    gridState.scrollToItem(LIBRARY_STATIC_ITEM_COUNT + section.firstRowIndex)
                }
            },
            onDismiss = { showMonthSheet = false },
        )
    }
}

private fun pagingKey(
    layout: TimelineLayout?,
    items: LazyPagingItems<TimelineRow>,
    index: Int,
): Any = layout?.entryAt(index)?.key?.stableId
    ?: items.peek(index)?.key?.stableId
    ?: "library:paging:$index"

private fun pagingContentType(
    layout: TimelineLayout?,
    items: LazyPagingItems<TimelineRow>,
    index: Int,
): Any = items.peek(index)?.contentType
    ?: when (val entry = layout?.entryAt(index)) {
        is TimelineLayoutEntry.Header -> if (entry.isMonthHeader) {
            TimelineRow.CONTENT_TYPE_MONTH_HEADER
        } else {
            TimelineRow.CONTENT_TYPE_DAY_HEADER
        }

        is TimelineLayoutEntry.Media -> TimelineRow.CONTENT_TYPE_PLACEHOLDER
        null -> TimelineRow.CONTENT_TYPE_PLACEHOLDER
    }

private fun LazyGridItemSpanScope.pagingSpan(
    layout: TimelineLayout?,
    index: Int,
): GridItemSpan = if (layout?.entryAt(index) is TimelineLayoutEntry.Header) {
    GridItemSpan(maxLineSpan)
} else {
    GridItemSpan(1)
}

private data class PendingPinchAnchor(
    val rowIndex: Int,
    val withinItemPx: Float,
    val centroidYPx: Float,
    val columns: Int,
)
