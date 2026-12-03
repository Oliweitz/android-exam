package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.gallery

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentGalleryBinding

/**
 * 作品库：网格、空态与详情入口。
 * 持久化仓储（Room）由 C 交付后替换 AppContainer 中的 fake 实现，本页无需改动。
 */
class GalleryFragment : Fragment() {

    private var _binding: FragmentGalleryBinding? = null
    private val binding get() = requireNotNull(_binding)

    private val viewModel: GalleryViewModel by viewModels {
        GalleryViewModel.factory(container)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGalleryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // 传入 filesDir：仓储里存的是相对路径，展示时再拼成真实文件。
        val adapter = ArtworkAdapter(requireContext().filesDir) { artwork ->
            findNavController().navigate(
                R.id.action_gallery_to_artwork,
                bundleOf("artworkId" to artwork.id)
            )
        }
        binding.artworkGrid.adapter = adapter
        binding.galleryFilterChips.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.setFilter(
                if (checkedIds.firstOrNull() == R.id.chip_gallery_favorites) {
                    GalleryFilter.FAVORITES
                } else {
                    GalleryFilter.ALL
                }
            )
        }
        binding.btnGalleryToStage.setOnClickListener {
            findNavController().navigate(R.id.action_gallery_to_stage)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.items.collect { items ->
                    adapter.submitList(items)
                    binding.galleryEmpty.isVisible = items.isEmpty()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.artworkGrid.adapter = null
        _binding = null
    }
}
