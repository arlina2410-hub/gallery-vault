package com.example.gallerypoc.feature.gallery.library

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.gallerypoc.core.database.dao.TimelineDao
import com.example.gallerypoc.core.database.dao.TimelineSortRow
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferenceState
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferences
import com.example.gallerypoc.feature.gallery.timeline.ColumnCounts
import com.example.gallerypoc.feature.gallery.timeline.OnThisDayMemories
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayout
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutMode
import com.example.gallerypoc.feature.gallery.timeline.TimelinePagingSource
import com.example.gallerypoc.feature.gallery.timeline.TimelineRow
import com.example.gallerypoc.feature.gallery.timeline.onThisDayMemories
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ScrollAnchor(
    val key: String,
    val offsetPx: Int,
)

data class LibraryUiState(
    val filter: TimelineFilter = TimelineFilter.ALL,
    val columns: Int = ColumnCounts.DEFAULT,
    val hiddenBucketIds: Set<String> = emptySet(),
    val layout: TimelineLayout? = null,
    val layoutRevision: Long = 0L,
    val loadedRevision: Long = -1L,
    val onThisDay: OnThisDayMemories = OnThisDayMemories(emptyList(), emptyList()),
    val today: LocalDate = LocalDate.of(1970, 1, 1),
    val dismissedOnThisDayDate: String? = null,
)

class LibraryViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val timelineDao: TimelineDao,
    private val preferences: LibraryPreferences,
    private val clock: Clock,
    private val zoneId: ZoneId,
) : ViewModel() {

    private data class LayoutQuery(
        val filter: TimelineFilter,
        val hiddenBucketIds: Set<String>,
        val mode: TimelineLayoutMode,
    )

    private data class LayoutSnapshot(
        val layout: TimelineLayout,
        val onThisDay: OnThisDayMemories,
        val today: LocalDate,
        val revision: Long,
        val filter: TimelineFilter,
        val hiddenBucketIds: Set<String>,
    )

    private val todayTrigger = MutableStateFlow(clock.nowMs())
    private val todayFlow: StateFlow<LocalDate> = todayTrigger
        .map { now -> Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, currentToday())

    private val filterFlow: StateFlow<TimelineFilter> = savedStateHandle
        .getStateFlow(KEY_FILTER, TimelineFilter.ALL.name)
        .map(TimelineFilter::fromSavedName)
        .stateIn(viewModelScope, SharingStarted.Eagerly, TimelineFilter.ALL)

    private val preferenceState: StateFlow<LibraryPreferenceState> = preferences.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryPreferenceState())

    private val pagerRevision = MutableStateFlow(-1L)
    private var revisionCounter: Long = 0L

    private val _restoreAnchor = MutableStateFlow(readSavedAnchor())
    val restoreAnchor: StateFlow<ScrollAnchor?> = _restoreAnchor

    @OptIn(ExperimentalCoroutinesApi::class)
    private val layoutFlow: StateFlow<LayoutSnapshot?> = combine(
        combine(
            filterFlow,
            preferenceState.map { it.hiddenBucketIds }.distinctUntilChanged(),
            preferenceState.map { TimelineLayoutMode.forColumns(it.columnCount) }.distinctUntilChanged(),
        ) { filter, hidden, mode -> LayoutQuery(filter, hidden, mode) },
        todayFlow,
    ) { query, today -> query to today }
        .flatMapLatest { (query, today) ->
            val hidden = TimelineLayout.hiddenBucketList(query.hiddenBucketIds)
            val allRows = timelineDao.observeTimelineRows(TimelineFilter.ALL.queryName, hidden)
            val filteredRows: Flow<Pair<List<TimelineSortRow>, List<TimelineSortRow>>> =
                if (query.filter == TimelineFilter.ALL) {
                    allRows.map { rows -> rows to rows }
                } else {
                    combine(
                        timelineDao.observeTimelineRows(query.filter.queryName, hidden),
                        allRows,
                    ) { filtered, all -> filtered to all }
                }
            filteredRows.map { (filtered, all) ->
                val layout = TimelineLayout.build(filtered, query.mode, zoneId)
                LayoutSnapshot(
                    layout = layout,
                    onThisDay = onThisDayMemories(all, today, zoneId),
                    today = today,
                    revision = ++revisionCounter,
                    filter = query.filter,
                    hiddenBucketIds = query.hiddenBucketIds,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val pagingData: Flow<PagingData<TimelineRow>> = layoutFlow
        .filterNotNull()
        .flatMapLatest { snapshot ->
            val anchorIndex = readSavedAnchor()
                ?.key
                ?.let(snapshot.layout::indexOfKey)
                ?.takeIf { !snapshot.layout.isEmpty }
                ?.coerceIn(0, snapshot.layout.rowCount - 1)
            Pager(
                config = TimelinePagingSource.pagingConfig(),
                initialKey = anchorIndex,
                pagingSourceFactory = {
                    TimelinePagingSource(
                        dao = timelineDao,
                        filter = snapshot.filter,
                        hiddenBucketIds = TimelineLayout.hiddenBucketList(snapshot.hiddenBucketIds),
                        layout = snapshot.layout,
                        revision = snapshot.revision,
                        onPageLoaded = { revision -> pagerRevision.value = revision },
                    )
                },
            ).flow.onStart { pagerRevision.value = -1L }
        }
        .cachedIn(viewModelScope)

    val uiState: StateFlow<LibraryUiState> = combine(
        filterFlow,
        preferenceState,
        layoutFlow,
        pagerRevision,
    ) { filter, prefs, snapshot, loadedRevision ->
        LibraryUiState(
            filter = if (snapshot == null) filter else snapshot.filter,
            columns = prefs.columnCount,
            hiddenBucketIds = prefs.hiddenBucketIds,
            layout = snapshot?.layout,
            layoutRevision = snapshot?.revision ?: 0L,
            loadedRevision = loadedRevision,
            onThisDay = snapshot?.onThisDay ?: OnThisDayMemories(emptyList(), emptyList()),
            today = snapshot?.today ?: todayFlow.value,
            dismissedOnThisDayDate = prefs.dismissedOnThisDayDate,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        LibraryUiState(today = todayFlow.value),
    )

    fun onResume() {
        todayTrigger.value = clock.nowMs()
    }

    fun setFilter(filter: TimelineFilter) {
        if (filterFlow.value == filter) return
        savedStateHandle[KEY_FILTER] = filter.name
        clearSavedAnchor()
        _restoreAnchor.value = null
    }

    fun setColumnCount(columns: Int) {
        val normalized = ColumnCounts.normalize(columns)
        viewModelScope.launch { preferences.setColumnCount(normalized) }
    }

    /** P6 Albums UI uses this hook to keep chosen albums out of the timeline. */
    fun setHiddenBucketIds(bucketIds: Set<String>) {
        viewModelScope.launch { preferences.setHiddenBucketIds(bucketIds) }
    }

    fun dismissOnThisDay() {
        val today = uiState.value.today
        viewModelScope.launch { preferences.dismissOnThisDay(today) }
    }

    fun saveScrollAnchor(key: String?, offsetPx: Int) {
        if (key == null) {
            clearSavedAnchor()
        } else {
            savedStateHandle[KEY_SCROLL_KEY] = key
            savedStateHandle[KEY_SCROLL_OFFSET] = offsetPx
        }
    }

    fun consumeRestoreAnchor() {
        _restoreAnchor.value = null
    }

    private fun readSavedAnchor(): ScrollAnchor? {
        val key = savedStateHandle.get<String>(KEY_SCROLL_KEY) ?: return null
        val offset = savedStateHandle.get<Int>(KEY_SCROLL_OFFSET) ?: 0
        return ScrollAnchor(key = key, offsetPx = offset)
    }

    private fun clearSavedAnchor() {
        savedStateHandle.remove<String>(KEY_SCROLL_KEY)
        savedStateHandle.remove<Int>(KEY_SCROLL_OFFSET)
    }

    private fun currentToday(): LocalDate =
        Instant.ofEpochMilli(clock.nowMs()).atZone(zoneId).toLocalDate()

    companion object {
        private const val KEY_FILTER = "library_filter"
        private const val KEY_SCROLL_KEY = "library_scroll_key"
        private const val KEY_SCROLL_OFFSET = "library_scroll_offset"

        fun factory(
            context: Context,
            timelineDao: TimelineDao,
            clock: Clock = SystemClock,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    LibraryViewModel(
                        savedStateHandle = createSavedStateHandle(),
                        timelineDao = timelineDao,
                        preferences = LibraryPreferences(appContext),
                        clock = clock,
                        zoneId = zoneId,
                    )
                }
            }
        }
    }
}
