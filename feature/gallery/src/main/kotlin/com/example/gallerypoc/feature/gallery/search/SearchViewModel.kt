package com.example.gallerypoc.feature.gallery.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.gallerypoc.core.database.dao.GalleryDao
import com.example.gallerypoc.core.model.Clock
import com.example.gallerypoc.core.model.SystemClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class SearchUiState(
    val query: String = "",
    val sort: GallerySort = GallerySort.DATE_TAKEN,
    /** False while the debounce or Room query for the current text/sort is still in flight. */
    val settled: Boolean = true,
    val rows: List<SearchListItem> = emptyList(),
    val today: LocalDate = LocalDate.of(1970, 1, 1),
    val failed: Boolean = false,
)

private data class SearchSnapshot(
    val text: String,
    val sort: GallerySort,
    val rows: List<SearchListItem>,
    val failed: Boolean = false,
)

/**
 * Debounced natural-language search over filename, album display name and capture date, with
 * sort options. Query text and sort are small and restored via SavedStateHandle; results are
 * never stored there.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val galleryDao: GalleryDao,
    private val clock: Clock,
    private val zoneId: ZoneId,
) : ViewModel() {
    private val rawQuery: StateFlow<String> = savedStateHandle.getStateFlow(KEY_QUERY, "")

    private val sortFlow: StateFlow<GallerySort> = savedStateHandle
        .getStateFlow(KEY_SORT, GallerySort.DATE_TAKEN.name)
        .map(GallerySort::fromSavedName)
        .stateIn(viewModelScope, SharingStarted.Eagerly, GallerySort.DATE_TAKEN)

    private val debouncedText: Flow<String> = rawQuery
        .debounce(SEARCH_DEBOUNCE_MS)
        .map { it.trim() }
    private val retryTrigger = MutableStateFlow(0)

    private val snapshots: Flow<SearchSnapshot> = combine(
        debouncedText,
        sortFlow,
        retryTrigger,
    ) { text, sort, _ -> text to sort }
        .flatMapLatest { (text, sort) ->
            val parsed = SearchQuery.parse(text, zoneId)
            if (parsed.isEmpty) {
                flowOf(SearchSnapshot(text = text, sort = sort, rows = emptyList()))
            } else {
                galleryDao.observeSearchResults(
                    pattern = parsed.likePattern,
                    dateFromMs = parsed.dateRange?.fromMs,
                    dateToMsExclusive = parsed.dateRange?.toMsExclusive,
                    sort = sort.queryName,
                ).map { entities ->
                    SearchSnapshot(
                        text = text,
                        sort = sort,
                        rows = SearchListBuilder.build(entities, sort, zoneId),
                    )
                }.catch {
                    emit(SearchSnapshot(text = text, sort = sort, rows = emptyList(), failed = true))
                }
            }
        }

    val uiState: StateFlow<SearchUiState> = combine(
        rawQuery,
        sortFlow,
        snapshots,
    ) { raw, sort, snapshot ->
        val trimmed = raw.trim()
        val settled = snapshot.text == trimmed && snapshot.sort == sort
        SearchUiState(
            query = raw,
            sort = sort,
            settled = settled,
            rows = if (settled && !snapshot.failed) snapshot.rows else emptyList(),
            today = currentToday(),
            failed = settled && snapshot.failed,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        SearchUiState(
            query = savedStateHandle.get<String>(KEY_QUERY).orEmpty(),
            sort = GallerySort.fromSavedName(savedStateHandle.get<String>(KEY_SORT)),
            settled = savedStateHandle.get<String>(KEY_QUERY).isNullOrBlank(),
            today = currentToday(),
        ),
    )

    fun onQueryChange(value: String) {
        savedStateHandle[KEY_QUERY] = value
    }

    fun clearQuery() {
        savedStateHandle[KEY_QUERY] = ""
    }

    fun onSortChange(sort: GallerySort) {
        savedStateHandle[KEY_SORT] = sort.name
    }

    fun retry() {
        retryTrigger.value += 1
    }

    private fun currentToday(): LocalDate =
        Instant.ofEpochMilli(clock.nowMs()).atZone(zoneId).toLocalDate()

    companion object {
        private const val KEY_QUERY = "search_query"
        private const val KEY_SORT = "search_sort"
        val SEARCH_DEBOUNCE_MS: Long = 250L

        fun factory(
            galleryDao: GalleryDao,
            clock: Clock = SystemClock,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SearchViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    galleryDao = galleryDao,
                    clock = clock,
                    zoneId = zoneId,
                )
            }
        }
    }
}
