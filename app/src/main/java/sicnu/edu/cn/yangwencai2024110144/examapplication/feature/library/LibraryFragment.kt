package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioFormats
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Playlist
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.DialogPlaylistNameBinding
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentLibraryBinding

/**
 * 乐库页：D 负责页面装配与交互，扫描/收藏/导入/移除能力由 C 的仓储提供。
 * 搜索、全部/收藏/已导入筛选、权限引导与播放全部通过 ViewModel 驱动。
 */
class LibraryFragment : Fragment() {

    private var _binding: FragmentLibraryBinding? = null
    private val binding get() = requireNotNull(_binding)

    private val viewModel: LibraryViewModel by viewModels {
        LibraryViewModel.factory(container)
    }

    private val adapter = TrackAdapter(
        onClick = { viewModel.play(it.track) },
        onFavoriteClick = { viewModel.toggleFavorite(it) },
        onLongClick = { item -> if (_binding != null) showTrackActions(item) }
    )

    // 记录是否已经弹过“为什么需要音乐权限”的说明，旋转屏幕后不重复打扰。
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
                showPermissionHint()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        permissionRequested = savedInstanceState?.getBoolean(KEY_PERMISSION_REQUESTED) ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_PERMISSION_REQUESTED, permissionRequested)
        super.onSaveInstanceState(outState)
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
        // 除了 audio/*，还要列出 OGG 的 MIME 别名：部分文件管理器会把 .ogg
        // 标成 application/ogg，只过滤 audio/* 时这些文件不会出现在选择器里。
        binding.btnLibraryImport.setOnClickListener {
            pickAudio.launch(AudioFormats.PICKER_MIME_TYPES)
        }
        binding.btnCreatePlaylist.setOnClickListener { showCreatePlaylistDialog() }
        // 筛选只更新 ViewModel 状态，列表由 combine(曲库, 收藏, 搜索词, 筛选) 自动重算。
        binding.filterChips.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.setFilter(
                when (checkedIds.firstOrNull()) {
                    R.id.chip_favorites -> LibraryFilter.FAVORITES
                    R.id.chip_imported -> LibraryFilter.IMPORTED
                    else -> LibraryFilter.ALL
                }
            )
        }
        hadMusicPermission = hasMusicPermission()
        if (!hadMusicPermission) {
            if (permissionRequested) showPermissionHint() else requestMusicPermissionOnce()
        }
        observeState()
    }

    /** 长按歌曲：加入歌单 /（仅导入歌曲）移出曲库。 */
    private fun showTrackActions(item: LibraryItem) {
        val isImported = item.track.mediaId < 0
        val options = buildList {
            add(getString(R.string.library_track_add_to_playlist))
            if (isImported) add(getString(R.string.library_track_remove_from_library))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(item.track.title)
            .setItems(options.toTypedArray()) { _, which ->
                when {
                    which == 0 -> showAddToPlaylistDialog(item.track)
                    isImported && which == 1 -> showRemoveDialog(item)
                }
            }
            .show()
    }

    private fun showAddToPlaylistDialog(track: Track) {
        val playlists = viewModel.playlists.value
        if (playlists.isEmpty()) {
            showCreatePlaylistDialog(track)
            return
        }
        val options = playlists.map { it.name } + getString(R.string.library_playlist_new_option)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.library_playlist_add_title)
            .setItems(options.toTypedArray()) { _, which ->
                if (which in playlists.indices) {
                    viewModel.addToPlaylist(playlists[which], track)
                } else {
                    showCreatePlaylistDialog(track)
                }
            }
            .show()
    }

    /** 新建歌单对话框；[trackToAdd] 不为空时创建后立即把歌曲加进去。 */
    private fun showCreatePlaylistDialog(trackToAdd: Track? = null) {
        val dialogBinding = DialogPlaylistNameBinding.inflate(layoutInflater)
        dialogBinding.inputPlaylistName.doAfterTextChanged {
            dialogBinding.playlistNameLayout.error = null
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.library_playlist_create)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.library_playlist_create_confirm, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = dialogBinding.inputPlaylistName.text?.toString().orEmpty().trim()
                if (name.isEmpty()) {
                    dialogBinding.playlistNameLayout.error =
                        getString(R.string.library_playlist_name_empty)
                    return@setOnClickListener
                }
                viewModel.createPlaylist(name, trackToAdd)
                dialog.dismiss()
            }
            dialogBinding.inputPlaylistName.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        dialog.show()
    }

    /** 歌单内容弹窗：点歌播放、播放全部、删除歌单。 */
    private fun showPlaylistDialog(event: LibraryEvent.OpenPlaylist) {
        val tracks = event.tracks
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(event.playlist.name)
            .setNegativeButton(R.string.library_playlist_close, null)
            .setNeutralButton(R.string.library_playlist_delete) { _, _ ->
                confirmDeletePlaylist(event.playlist)
            }

        if (tracks.isEmpty()) {
            builder.setMessage(R.string.library_playlist_dialog_empty)
        } else {
            builder.setItems(tracks.map { it.title }.toTypedArray()) { _, which ->
                viewModel.playPlaylistTracks(tracks, which)
            }
            builder.setPositiveButton(R.string.library_playlist_play_all) { _, _ ->
                viewModel.playPlaylistTracks(tracks, 0)
            }
        }
        builder.show()
    }

    private fun confirmDeletePlaylist(playlist: Playlist) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.library_playlist_delete_title)
            .setMessage(R.string.library_playlist_delete_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.library_playlist_delete_confirm) { _, _ ->
                viewModel.deletePlaylist(playlist)
            }
            .show()
    }

    private fun renderPlaylists(playlists: List<Playlist>) {
        val row = _binding?.playlistRow ?: return
        row.removeAllViews()
        binding.playlistEmpty.isVisible = playlists.isEmpty()
        playlists.forEach { playlist ->
            val chip = layoutInflater.inflate(R.layout.item_playlist_chip, row, false) as Chip
            chip.text = getString(
                R.string.library_playlist_chip,
                playlist.name,
                playlist.trackCount
            )
            chip.setOnClickListener { viewModel.openPlaylist(playlist) }
            row.addView(chip)
        }
    }

    private fun showRemoveDialog(item: LibraryItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.library_remove_title)
            .setMessage(R.string.library_remove_body)
            .setNegativeButton(R.string.library_remove_cancel, null)
            .setPositiveButton(R.string.library_remove_confirm) { _, _ ->
                viewModel.removeImported(item)
            }
            .show()
    }

    private fun handleEvent(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.PlaylistCreated -> showMessage(
                getString(R.string.library_playlist_created, event.name)
            )
            is LibraryEvent.PlaylistDeleted -> showMessage(
                getString(R.string.library_playlist_deleted, event.name)
            )
            is LibraryEvent.AddedToPlaylist -> showMessage(
                getString(R.string.library_playlist_added, event.trackTitle, event.playlistName)
            )
            is LibraryEvent.OpenPlaylist -> showPlaylistDialog(event)
        }
    }

    private fun showMessage(message: String) {
        if (_binding == null) return
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
    }

    override fun onStart() {
        super.onStart()
        // 从系统设置返回、权限由无变有时补一次扫描
        if (!hadMusicPermission && hasMusicPermission()) {
            hadMusicPermission = true
            viewModel.refresh()
        }
    }

    /** 首次申请前先说明用途；拒绝后仍可使用“添加音乐”导入的歌曲。 */
    private fun requestMusicPermissionOnce() {
        if (permissionRequested) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.library_permission_title)
            .setMessage(R.string.library_permission_body)
            .setNegativeButton(R.string.library_permission_later, null)
            .setPositiveButton(R.string.library_permission_continue) { _, _ ->
                permissionRequested = true
                requestMusicPermission.launch(musicPermissions())
            }
            .show()
    }

    /** 被拒绝后引导用户去系统设置手动授权。 */
    private fun showPermissionHint() {
        val root = _binding?.root ?: return
        Snackbar.make(root, R.string.library_permission_hint, Snackbar.LENGTH_LONG)
            .setAction(R.string.library_permission_settings) { openAppSettings() }
            .show()
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", requireContext().packageName, null)
        )
        runCatching { startActivity(intent) }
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

    /** 列表/加载/导入/移除结果全部来自 ViewModel，页面不直接访问仓储。 */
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
                launch {
                    viewModel.removeResult.collect { removed ->
                        val message = if (removed) {
                            R.string.library_removed
                        } else {
                            R.string.library_remove_failed
                        }
                        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
                    }
                }
                launch { viewModel.playlists.collect(::renderPlaylists) }
                launch { viewModel.events.collect(::handleEvent) }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.trackList.adapter = null
        _binding = null
    }

    private companion object {
        const val KEY_PERMISSION_REQUESTED = "key_permission_requested"
    }
}
