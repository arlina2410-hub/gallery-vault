package com.example.gallerypoc.feature.gallery.viewer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.gallerypoc.core.database.MediaIndexTransactions
import com.example.gallerypoc.core.database.dao.TimelineDao
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.feature.gallery.timeline.MediaKey
import com.example.gallerypoc.feature.gallery.timeline.TimelineFilter
import com.example.gallerypoc.feature.gallery.timeline.TimelineLayout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ViewerUiState(
    val items: List<LocalMediaEntity> = emptyList(),
    val currentKey: MediaKey? = null,
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
)

private data class ViewerQuery(
    val filter: TimelineFilter,
    val hiddenBucketIds: Set<String>,
)

private data class ViewerItems(
    val items: List<LocalMediaEntity>,
    val loaded: Boolean,
    val failed: Boolean = false,
)

class ViewerViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val timelineDao: TimelineDao,
    private val mediaIndexTransactions: MediaIndexTransactions,
) : ViewModel() {

    private val query = MutableStateFlow<ViewerQuery?>(null)
    private val currentKeyFlow = MutableStateFlow(readSavedKey())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val results = query
        .filterNotNull()
        .flatMapLatest { current ->
            timelineDao.observeFilteredMedia(
                filter = current.filter.queryName,
                hiddenBucketIds = TimelineLayout.hiddenBucketList(current.hiddenBucketIds),
            )
                .map { list -> ViewerItems(items = list, loaded = true, failed = false) }
                .onStart { emit(ViewerItems(items = emptyList(), loaded = false, failed = false)) }
                .catch { emit(ViewerItems(items = emptyList(), loaded = true, failed = true)) }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            ViewerItems(items = emptyList(), loaded = false, failed = false),
        )

    val uiState: StateFlow<ViewerUiState> =
        combine(results, currentKeyFlow) { result, key ->
            ViewerUiState(
                items = result.items,
                currentKey = key,
                isLoading = !result.loaded,
                loadFailed = result.failed,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ViewerUiState())

    /**
     * Opens a viewer session. A restored [SavedStateHandle] current key wins over the initial key
     * so process death returns to the page that was showing; a fresh open uses [launch]'s key.
     * Repeating the same open is a no-op so prefetching before composition is safe.
     */
    fun open(launch: ViewerLaunch) {
        val key = currentKeyFlow.value ?: launch.key
        selectKey(key)
        val next = ViewerQuery(
            filter = launch.filter,
            hiddenBucketIds = launch.hiddenBucketIds,
        )
        if (query.value != next) {
            query.value = next
        }
    }

    fun selectKey(key: MediaKey) {
        if (currentKeyFlow.value != key) {
            currentKeyFlow.value = key
        }
        savedStateHandle[KEY_VOLUME] = key.volumeName
        savedStateHandle[KEY_ID] = key.mediaStoreId
    }

    fun setFavorite(favorite: Boolean) {
        val key = currentKeyFlow.value ?: return
        viewModelScope.launch {
            mediaIndexTransactions.setFavorite(
                volumeName = key.volumeName,
                mediaStoreId = key.mediaStoreId,
                favorite = favorite,
            )
        }
    }

    fun close() {
        query.value = null
        currentKeyFlow.value = null
        savedStateHandle.remove<String>(KEY_VOLUME)
        savedStateHandle.remove<Long>(KEY_ID)
    }

    private fun readSavedKey(): MediaKey? {
        val volume = savedStateHandle.get<String>(KEY_VOLUME) ?: return null
        val id = savedStateHandle.get<Long>(KEY_ID) ?: return null
        return MediaKey(volume, id)
    }

    companion object {
        private const val KEY_VOLUME = "viewer_current_volume"
        private const val KEY_ID = "viewer_current_media_store_id"

        fun factory(
            timelineDao: TimelineDao,
            mediaIndexTransactions: MediaIndexTransactions,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ViewerViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    timelineDao = timelineDao,
                    mediaIndexTransactions = mediaIndexTransactions,
                )
            }
        }
    }
}
