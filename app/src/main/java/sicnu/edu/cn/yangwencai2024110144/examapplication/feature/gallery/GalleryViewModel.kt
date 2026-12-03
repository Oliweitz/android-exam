package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.AppContainer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork

/** 作品库筛选：全部 / 仅收藏。 */
enum class GalleryFilter { ALL, FAVORITES }

/**
 * 作品库列表状态：只读 observeAll 的 Flow；删除/收藏写回仓储后列表自动刷新。
 */
class GalleryViewModel(
    private val artworks: ArtworkRepository
) : ViewModel() {

    private val _filter = MutableStateFlow(GalleryFilter.ALL)

    val items: StateFlow<List<Artwork>> =
        combine(artworks.observeAll(), _filter) { list, filter ->
            if (filter == GalleryFilter.FAVORITES) list.filter { it.favorite } else list
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun setFilter(filter: GalleryFilter) {
        _filter.value = filter
    }

    fun delete(id: Long) {
        viewModelScope.launch { artworks.delete(id) }
    }

    fun setFavorite(id: Long, favorite: Boolean) {
        viewModelScope.launch { artworks.setFavorite(id, favorite) }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { GalleryViewModel(container.artworks) }
        }
    }
}
