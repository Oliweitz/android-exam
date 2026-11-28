package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.AppContainer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.PlaybackController
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.LibraryRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

data class LibraryItem(val track: Track, val favorite: Boolean)

class LibraryViewModel(
    private val library: LibraryRepository,
    private val playback: PlaybackController
) : ViewModel() {

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    private val _query = MutableStateFlow("")
    private val _loading = MutableStateFlow(false)

    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val favorites = library.observeFavorites()
        .map { list -> list.map { it.mediaId }.toSet() }

    val items: StateFlow<List<LibraryItem>> = combine(_tracks, _query, favorites) { tracks, query, favoriteIds ->
        tracks.asSequence()
            .filter { track ->
                query.isBlank() ||
                    track.title.contains(query, ignoreCase = true) ||
                    track.artist?.contains(query, ignoreCase = true) == true
            }
            .map { LibraryItem(it, it.mediaId in favoriteIds) }
            .toList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            library.refreshLibrary().onSuccess { _tracks.value = it }
            _loading.value = false
        }
    }

    fun setQuery(query: String) {
        _query.value = query
    }

    fun play(track: Track) {
        val tracks = items.value.map { it.track }
        val index = tracks.indexOfFirst { it.mediaId == track.mediaId }.coerceAtLeast(0)
        playback.setQueue(tracks, index)
    }

    fun playAll() {
        val tracks = items.value.map { it.track }
        if (tracks.isNotEmpty()) playback.setQueue(tracks, 0)
    }

    fun playDemo() {
        val tracks = items.value.map { it.track }
        val demo = tracks.firstOrNull { it.mediaId == Track.DEMO_MEDIA_ID }
            ?: tracks.firstOrNull()
            ?: return
        play(demo)
    }

    fun toggleFavorite(item: LibraryItem) {
        viewModelScope.launch {
            library.setFavorite(item.track.mediaId, !item.favorite)
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LibraryViewModel(container.library, container.playback)
            }
        }
    }
}
