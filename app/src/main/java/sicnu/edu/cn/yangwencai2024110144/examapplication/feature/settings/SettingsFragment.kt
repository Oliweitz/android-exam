package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.settings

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
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sicnu.edu.cn.yangwencai2024110144.examapplication.BuildConfig
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.EchoCanvasApp
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AppSettings
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.ThemeMode
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentSettingsBinding
import java.io.File
import java.util.Locale

/**
 * 设置页：主题、画质、减少动效、权限状态、缓存清理、关于与 Debug 诊断。
 * 所有设置写入 SettingsRepository，页面本身不保存业务状态。
 */
class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = requireNotNull(_binding)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.valueVersion.text = BuildConfig.VERSION_NAME
        binding.rowDiagnostics.isVisible = BuildConfig.DEBUG

        binding.rowTeam.setOnClickListener {
            showMessage(R.string.settings_team, getString(R.string.settings_team_message))
        }
        binding.rowLicenses.setOnClickListener {
            showMessage(R.string.settings_licenses, getString(R.string.settings_licenses_message))
        }
        binding.rowPrivacy.setOnClickListener {
            showMessage(R.string.settings_privacy, getString(R.string.settings_privacy_message))
        }
        binding.rowDiagnostics.setOnClickListener { showDiagnostics() }
        binding.rowTheme.setOnClickListener { showThemeDialog() }
        binding.rowQuality.setOnClickListener { showQualityDialog() }
        binding.btnAppSettings.setOnClickListener { openSystemSettings() }
        binding.btnCleanStorage.setOnClickListener { cleanCache() }
        binding.switchReducedMotion.setOnCheckedChangeListener { _, checked ->
            container.settings.setReducedMotion(checked)
        }

        observeSettings()
        updatePermissionStatus()
        updateStorageUsage()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) updatePermissionStatus()
    }

    private fun observeSettings() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.settings.settings.collect(::renderSettings)
            }
        }
    }

    private fun renderSettings(settings: AppSettings) {
        binding.valueTheme.text = settings.themeMode.label
        binding.valueQuality.text = settings.quality.label
        if (binding.switchReducedMotion.isChecked != settings.reducedMotion) {
            binding.switchReducedMotion.isChecked = settings.reducedMotion
        }
    }

    /** 主题写回设置后立即调用 Application.applyThemeMode，进程内所有页面即时生效。 */
    private fun showThemeDialog() {
        val modes = ThemeMode.entries.toList()
        val labels = modes.map { it.label }.toTypedArray()
        val currentIndex = modes.indexOf(container.settings.settings.value.themeMode)
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.settings_theme_dialog_title)
            .setSingleChoiceItems(labels, currentIndex) { dialog, which ->
                val mode = modes[which]
                container.settings.setThemeMode(mode)
                (requireActivity().application as EchoCanvasApp).applyThemeMode(mode)
                dialog.dismiss()
            }
            .show()
    }

    private fun showQualityDialog() {
        val qualities = RenderQuality.entries.toList()
        val labels = qualities.map { it.label }.toTypedArray()
        val currentIndex = qualities.indexOf(container.settings.settings.value.quality)
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.settings_quality_dialog_title)
            .setSingleChoiceItems(labels, currentIndex) { dialog, which ->
                container.settings.setQuality(qualities[which])
                dialog.dismiss()
            }
            .show()
    }

    /** 每次 onResume 都重新查询：用户从系统设置授权返回后能立刻看到最新状态。 */
    private fun updatePermissionStatus() {
        val musicPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        binding.valueMusicPermission.text = permissionLabel(musicPermission)
        binding.valueMicPermission.text = permissionLabel(Manifest.permission.RECORD_AUDIO)
    }

    private fun permissionLabel(permission: String): String = getString(
        if (ContextCompat.checkSelfPermission(requireContext(), permission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            R.string.permission_granted
        } else {
            R.string.permission_denied
        }
    )

    private fun openSystemSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", requireContext().packageName, null)
        )
        startActivity(intent)
    }

    private fun updateStorageUsage() {
        viewLifecycleOwner.lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) { cacheSize() }
            binding.valueStorage.text = getString(
                R.string.settings_storage_usage,
                String.format(Locale.getDefault(), "%.1f MB", bytes / 1024f / 1024f)
            )
        }
    }

    /** 只清理可再生的缓存目录，作品原图与缩略图属于用户数据，不能在这里删除。 */
    private fun cleanCache() {
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                cacheDirs().filter { it.exists() }.forEach { dir ->
                    dir.listFiles()?.forEach { it.deleteRecursively() }
                }
            }
            updateStorageUsage()
            Snackbar.make(binding.root, R.string.settings_clean_done, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun cacheDirs(): List<File> = listOfNotNull(
        requireContext().cacheDir,
        requireContext().externalCacheDir
    )

    private fun cacheSize(): Long = cacheDirs()
        .filter { it.exists() }
        .sumOf { dir -> dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    /** Debug 诊断面板：汇总当前音源、播放、曲库、作品与渲染设置，方便联调定位。 */
    private fun showDiagnostics() {
        viewLifecycleOwner.lifecycleScope.launch {
            val tracks = container.library.refreshLibrary().getOrNull().orEmpty()
            val artworks = container.artworks.observeAll().first()
            val playbackState = container.playback.state.value
            val settings = container.settings.settings.value
            val message = getString(
                R.string.settings_diagnostics_message,
                container.audioArbiter.active.value?.name ?: "待机",
                playbackState.current?.title ?: "未播放",
                tracks.size,
                artworks.size,
                if (settings.reducedMotion) "开" else "关",
                settings.quality.label
            )
            showMessage(R.string.settings_diagnostics, message)
        }
    }

    private fun showMessage(titleRes: Int, message: String) {
        AlertDialog.Builder(requireContext())
            .setTitle(titleRes)
            .setMessage(message)
            .setPositiveButton(R.string.action_ok, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
