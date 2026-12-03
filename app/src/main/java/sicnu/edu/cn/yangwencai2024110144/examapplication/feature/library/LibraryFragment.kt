package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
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

    private var permissionRequested = false
    private var hadMusicPermission = false

    /** 系统文件选择器：把任意音频加入曲库 */
    private val pickAudio = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        val resolver = requireContext().contentResolver
        uris.forEach { uri ->
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        viewModel.importTracks(uris)
    }

    private val requestMusicPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.any { it }) {
                hadMusicPermission = true
                viewModel.refresh()
            } else {
                _binding?.root?.let {
                    Snackbar.make(it, R.string.library_permission_hint, Snackbar.LENGTH_LONG).show()
                }
            }
        }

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
        binding.btnLibraryImport.setOnClickListener { pickAudio.launch(arrayOf("audio/*")) }
        hadMusicPermission = hasMusicPermission()
        if (!hadMusicPermission) requestMusicPermissionOnce()
        observeState()
    }

    override fun onStart() {
        super.onStart()
        // 从系统设置返回、权限由无变有时补一次扫描
        if (!hadMusicPermission && hasMusicPermission()) {
            hadMusicPermission = true
            viewModel.refresh()
        }
    }

    /** 未授权时主动申请音乐读取权限；拒绝后仍可使用“添加音乐”导入的歌曲。 */
    private fun requestMusicPermissionOnce() {
        if (permissionRequested) return
        permissionRequested = true
        requestMusicPermission.launch(musicPermissions())
    }

    private fun musicPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun hasMusicPermission(): Boolean = musicPermissions().all {
        ContextCompat.checkSelfPermission(requireContext(), it) == PackageManager.PERMISSION_GRANTED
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
                launch {
                    viewModel.importResult.collect { count ->
                        val message = when {
                            count > 0 -> getString(R.string.library_imported, count)
                            count == 0 -> getString(R.string.library_imported_none)
                            else -> getString(R.string.library_import_failed)
                        }
                        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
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
