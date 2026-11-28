package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.AppContainer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork

class GalleryViewModel(
    private val artworks: ArtworkRepository
) : ViewModel() {

    val items: StateFlow<List<Artwork>> = artworks.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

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
