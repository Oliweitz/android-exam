package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.library

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentLibraryBinding

class LibraryFragment : Fragment() {

    private var _binding: FragmentLibraryBinding? = null
    private val binding get() = requireNotNull(_binding)

    private val viewModel: LibraryViewModel by viewModels {
        LibraryViewModel.factory(container)
    }

    private val adapter = TrackAdapter(
        onClick = { viewModel.play(it.track) },
        onFavoriteClick = { viewModel.toggleFavorite(it) }
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLibraryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.trackList.adapter = adapter
        binding.searchInput.doAfterTextChanged { text ->
            viewModel.setQuery(text?.toString().orEmpty())
        }
        binding.btnPlayAll.setOnClickListener { viewModel.playAll() }
        binding.btnLibraryDemo.setOnClickListener { viewModel.playDemo() }
        observeState()
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.items.collect { items ->
                        adapter.submitList(items)
                        binding.trackCount.text = getString(R.string.library_count, items.size)
                        binding.libraryEmpty.isVisible = items.isEmpty()
                        binding.btnPlayAll.isEnabled = items.isNotEmpty()
                    }
                }
                launch {
                    viewModel.loading.collect { loading ->
                        binding.libraryLoading.isVisible = loading
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.trackList.adapter = null
        _binding = null
    }
}
