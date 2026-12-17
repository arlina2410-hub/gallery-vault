package com.example.gallerypoc.feature.gallery.albums

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.gallerypoc.core.database.dao.AlbumSummaryRow
import com.example.gallerypoc.core.database.dao.GalleryDao
import com.example.gallerypoc.core.database.entity.LocalMediaEntity
import com.example.gallerypoc.feature.gallery.preferences.LibraryPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlbumsUiState(
    val albums: List<AlbumSummaryRow> = emptyList(),
    val hiddenBucketIds: Set<String> = emptySet(),
    val openBucketId: String? = null,
    val openAlbumMedia: List<LocalMediaEntity> = emptyList(),
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
)

private data class AlbumsLoad(
    val albums: List<AlbumSummaryRow> = emptyList(),
    val isLoading: Boolean = false,
    val failed: Boolean = false,
)

class AlbumsViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val galleryDao: GalleryDao,
    private val preferences: LibraryPreferences,
) : ViewModel() {
    private val openBucketId: StateFlow<String?> =
        savedStateHandle.getStateFlow(KEY_OPEN_BUCKET, null)
    private val retryTrigger = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val albumsLoad = retryTrigger.flatMapLatest {
        galleryDao.observeAlbums()
            .map<List<AlbumSummaryRow>, AlbumsLoad> { albums ->
                AlbumsLoad(albums = albums, isLoading = false, failed = false)
            }
            .onStart { emit(AlbumsLoad(isLoading = true, failed = false)) }
            .catch { emit(AlbumsLoad(isLoading = false, failed = true)) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val openAlbumMedia = openBucketId.flatMapLatest { bucketId ->
        if (bucketId == null) {
            flowOf(emptyList())
        } else {
            galleryDao.observeAlbumMedia(bucketId)
        }
    }

    val uiState: StateFlow<AlbumsUiState> = combine(
        albumsLoad,
        preferences.state,
        openBucketId,
        openAlbumMedia,
    ) { load, prefs, openId, media ->
        AlbumsUiState(
            albums = load.albums,
            hiddenBucketIds = prefs.hiddenBucketIds,
            openBucketId = openId,
            openAlbumMedia = if (openId == null) emptyList() else media,
            isLoading = load.isLoading,
            loadFailed = load.failed,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AlbumsUiState())

    fun retry() {
        retryTrigger.value += 1
    }

    fun openAlbum(bucketId: String) {
        savedStateHandle[KEY_OPEN_BUCKET] = bucketId
    }

    fun closeAlbum() {
        savedStateHandle.remove<String>(KEY_OPEN_BUCKET)
    }

    /** Hide/show an album in the Library timeline only; the album and its files stay intact. */
    fun setAlbumHidden(bucketId: String, hidden: Boolean) {
        viewModelScope.launch {
            val current = preferences.state.first().hiddenBucketIds
            preferences.setHiddenBucketIds(
                if (hidden) current + bucketId else current - bucketId,
            )
        }
    }

    companion object {
        private const val KEY_OPEN_BUCKET = "albums_open_bucket"

        fun factory(
            context: Context,
            galleryDao: GalleryDao,
        ): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer {
                    AlbumsViewModel(
                        savedStateHandle = createSavedStateHandle(),
                        galleryDao = galleryDao,
                        preferences = LibraryPreferences(appContext),
                    )
                }
            }
        }
    }
}
