package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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

/** 乐库列表筛选：全部 / 收藏 / 用户导入 */
enum class LibraryFilter { ALL, FAVORITES, IMPORTED }

/**
 * 乐库状态机：曲库、收藏、搜索词、筛选四路 Flow combine 成最终列表；
 * 播放统一交给 PlaybackController，页面不直接操作播放器。
 */
class LibraryViewModel(
    private val library: LibraryRepository,
    private val playback: PlaybackController
) : ViewModel() {

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    private val _query = MutableStateFlow("")
    private val _filter = MutableStateFlow(LibraryFilter.ALL)
    private val _loading = MutableStateFlow(false)

    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    val filter: StateFlow<LibraryFilter> = _filter.asStateFlow()

    /** 导入结果：>=0 为成功数量，-1 为失败 */
    private val _importResult = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val importResult: SharedFlow<Int> = _importResult.asSharedFlow()

    /** 移除导入歌曲的结果 */
    private val _removeResult = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val removeResult: SharedFlow<Boolean> = _removeResult.asSharedFlow()

    private val favorites = library.observeFavorites()
        .map { list -> list.map { it.mediaId }.toSet() }

    // 收藏集合来自仓储 Flow：在别处收藏/取消后，这里无需手动刷新即可同步。
    val items: StateFlow<List<LibraryItem>> =
        combine(_tracks, _query, favorites, _filter) { tracks, query, favoriteIds, filter ->
            tracks.asSequence()
                .filter { track ->
                    query.isBlank() ||
                        track.title.contains(query, ignoreCase = true) ||
                        track.artist?.contains(query, ignoreCase = true) == true
                }
                .filter { track ->
                    when (filter) {
                        LibraryFilter.ALL -> true
                        LibraryFilter.FAVORITES -> track.mediaId in favoriteIds
                        LibraryFilter.IMPORTED -> track.mediaId < 0
                    }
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

    fun setFilter(filter: LibraryFilter) {
        _filter.value = filter
    }

    /** 只允许移除用户导入的歌曲（mediaId < 0），MediaStore 扫描到的本地歌曲不可移除。 */
    fun removeImported(item: LibraryItem) {
        if (item.track.mediaId >= 0) return
        viewModelScope.launch {
            _removeResult.tryEmit(library.removeImportedTrack(item.track.mediaId))
        }
    }

    /** 把系统文件选择器选中的音频加入曲库。 */
    fun importTracks(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _loading.value = true
            library.importTracks(uris)
                .onSuccess { count ->
                    // 没有新增时不必再扫一遍 MediaStore
                    if (count > 0) {
                        library.refreshLibrary().onSuccess { _tracks.value = it }
                    }
                    _importResult.tryEmit(count)
                }
                .onFailure { _importResult.tryEmit(-1) }
            _loading.value = false
        }
    }

    /** 按当前筛选结果建队列，保证播放顺序与界面看到的一致。 */
    fun play(track: Track) {
        val tracks = items.value.map { it.track }
        val index = tracks.indexOfFirst { it.mediaId == track.mediaId }.coerceAtLeast(0)
        playback.setQueue(tracks, index)
    }

    fun playAll() {
        val tracks = items.value.map { it.track }
        if (tracks.isNotEmpty()) playback.setQueue(tracks, 0)
    }

    /** 空曲库或未授权音乐时的兜底：优先用列表里的演示曲，否则用 APK 内置演示曲。 */
    fun playDemo() {
        val tracks = items.value.map { it.track }
        val demo = tracks.firstOrNull { it.mediaId == Track.DEMO_MEDIA_ID }
            ?: tracks.firstOrNull()
            ?: Track.demo()
        if (tracks.isEmpty()) {
            playback.setQueue(listOf(demo), 0)
        } else {
            play(demo)
        }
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
