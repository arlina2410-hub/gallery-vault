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
import com.example.gallerypoc.core.database.MediaIndexTransactions
import com.example.gallerypoc.core.database.dao.GalleryDao
import com.example.gallerypoc.core.database.dao.TimelineDao
import com.example.gallerypoc.core.database.dao.TimelineSortRow
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.SystemClock
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferenceState
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferences
import com.example.gallerypoc.feature.gallery.selection.SelectionPolicy
import com.example.gallerypoc.feature.gallery.timeline.ColumnCounts
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.OnThisDayMemories
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayout
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayoutMode
import com.example.gallerypoc.feature.gallery.timeline.TimelinePagingSource
import com.example.gallerypoc.feature.gallery.timeline.TimelineRow
import com.example.gallerypoc.feature.gallery.timeline.onThisDayMemories
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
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

/** One-shot multi-select actions that need an Activity, launcher or snackbar in the UI layer. */
sealed interface LibrarySelectionEvent {
    data class Share(
        val entities: List<LocalMediaEntity>,
        val omittedCount: Int,
    ) : LibrarySelectionEvent

    data class RequestDelete(
        val entities: List<LocalMediaEntity>,
    ) : LibrarySelectionEvent
}

class LibraryViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val timelineDao: TimelineDao,
    private val galleryDao: GalleryDao,
    private val mediaIndexTransactions: MediaIndexTransactions,
    private val preferences: LibraryPreferences,
    private val clock: Clock,
    private val zoneId: ZoneId,
) : ViewModel() {
    private val _selectedKeys = MutableStateFlow<Set<MediaKey>>(emptySet())
    val selectedKeys: StateFlow<Set<MediaKey>> = _selectedKeys

    private val _pendingShowKey = MutableStateFlow<MediaKey?>(null)
    val pendingShowKey: StateFlow<MediaKey?> = _pendingShowKey

    private val _selectionEvents = MutableSharedFlow<LibrarySelectionEvent>(extraBufferCapacity = 4)
    val selectionEvents: SharedFlow<LibrarySelectionEvent> = _selectionEvents

    private var selectionAnchor: MediaKey? = null
    private var selectionJob: Job? = null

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
        clearSelection()
        savedStateHandle[KEY_FILTER] = filter.name
        clearSavedAnchor()
        _restoreAnchor.value = null
    }

    fun setColumnCount(columns: Int) {
        val normalized = ColumnCounts.normalize(columns)
        viewModelScope.launch { preferences.setColumnCount(normalized) }
    }

    /** P6 Albums UI writes hidden album IDs; the timeline excludes them via one SQL query. */
    fun setHiddenBucketIds(bucketIds: Set<String>) {
        viewModelScope.launch { preferences.setHiddenBucketIds(bucketIds) }
    }

    fun startSelection(key: MediaKey) {
        selectionJob?.cancel()
        selectionJob = null
        selectionAnchor = key
        _selectedKeys.value = setOf(key)
    }

    fun toggleSelection(key: MediaKey) {
        val current = _selectedKeys.value
        if (current.isEmpty()) {
            startSelection(key)
            return
        }
        selectionAnchor = key
        _selectedKeys.value = if (key in current) current - key else current + key
    }

    /**
     * Extends the selection from the long-press anchor to [target]. The ordered key list comes
     * from Room, so the range includes items on Paging pages that are not loaded yet.
     */
    fun extendSelection(target: MediaKey) {
        val anchor = selectionAnchor
        if (anchor == null) {
            startSelection(target)
            return
        }
        if (anchor == target) {
            _selectedKeys.value = setOf(anchor)
            return
        }
        selectionJob?.cancel()
        val filter = filterFlow.value.queryName
        val hidden = TimelineLayout.hiddenBucketList(preferenceState.value.hiddenBucketIds)
        selectionJob = viewModelScope.launch {
            val keys = galleryDao.orderedMediaKeys(filter, hidden)
                .map { MediaKey(it.volumeName, it.mediaStoreId) }
            if (selectionAnchor != anchor) return@launch
            _selectedKeys.value = SelectionPolicy.resolveRangeOrEndpoints(keys, anchor, target)
        }
    }

    fun selectAll() {
        selectionJob?.cancel()
        val filter = filterFlow.value.queryName
        val hidden = TimelineLayout.hiddenBucketList(preferenceState.value.hiddenBucketIds)
        selectionJob = viewModelScope.launch {
            val keys = galleryDao.orderedMediaKeys(filter, hidden)
                .map { MediaKey(it.volumeName, it.mediaStoreId) }
            if (keys.isNotEmpty()) {
                selectionAnchor = keys.first()
                _selectedKeys.value = keys.toCollection(LinkedHashSet())
            }
        }
    }

    fun clearSelection() {
        selectionJob?.cancel()
        selectionJob = null
        selectionAnchor = null
        _selectedKeys.value = emptySet()
    }

    fun shareSelected() {
        viewModelScope.launch {
            val entities = selectedEntities()
            if (entities.isEmpty()) return@launch
            val plan = SelectionPolicy.sharePlan(entities)
            _selectionEvents.emit(
                LibrarySelectionEvent.Share(
                    entities = plan.shared,
                    omittedCount = plan.omittedCount,
                ),
            )
        }
    }

    fun deleteSelected() {
        viewModelScope.launch {
            val entities = selectedEntities()
            if (entities.isNotEmpty()) {
                _selectionEvents.emit(LibrarySelectionEvent.RequestDelete(entities))
            }
        }
    }

    fun favoriteSelected() {
        viewModelScope.launch {
            val entities = selectedEntities()
            if (entities.isEmpty()) return@launch
            val makeFavorite = entities.any { !it.isFavorite }
            val volumeIds = entities.groupBy({ it.volumeName }, { it.mediaStoreId })
            mediaIndexTransactions.setFavorites(volumeIds, makeFavorite)
            clearSelection()
        }
    }

    private suspend fun selectedEntities(): List<LocalMediaEntity> {
        val keys = _selectedKeys.value
        if (keys.isEmpty()) return emptyList()
        val entities = ArrayList<LocalMediaEntity>(keys.size)
        for ((volumeName, group) in keys.groupBy { it.volumeName }) {
            val ids = group.map { it.mediaStoreId }
            for (chunk in SelectionPolicy.chunks(ids, SelectionPolicy.QUERY_CHUNK_SIZE)) {
                entities += galleryDao.mediaByVolumeAndIds(volumeName, chunk)
            }
        }
        return entities.sortedWith(
            compareByDescending<LocalMediaEntity> { it.sortTimeMs }
                .thenByDescending { it.mediaStoreId },
        )
    }

    /**
     * Jumps the Library to [key]: always shows the full timeline, unhides its album if hidden,
     * and asks the screen to scroll to its row once that layout has loaded.
     */
    fun showInLibrary(key: MediaKey) {
        clearSelection()
        viewModelScope.launch {
            val entity = galleryDao.findMedia(key.volumeName, key.mediaStoreId)
            val hidden = preferenceState.value.hiddenBucketIds
            if (entity != null && entity.bucketId in hidden) {
                preferences.setHiddenBucketIds(hidden - entity.bucketId)
            }
            if (filterFlow.value != TimelineFilter.ALL) {
                savedStateHandle[KEY_FILTER] = TimelineFilter.ALL.name
            }
            clearSavedAnchor()
            _restoreAnchor.value = null
            _pendingShowKey.value = key
        }
    }

    fun consumePendingShow() {
        _pendingShowKey.value = null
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
            galleryDao: GalleryDao,
            mediaIndexTransactions: MediaIndexTransactions,
            clock: Clock = SystemClock,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    LibraryViewModel(
                        savedStateHandle = createSavedStateHandle(),
                        timelineDao = timelineDao,
                        galleryDao = galleryDao,
                        mediaIndexTransactions = mediaIndexTransactions,
                        preferences = LibraryPreferences(appContext),
                        clock = clock,
                        zoneId = zoneId,
                    )
                }
            }
        }
    }
}
