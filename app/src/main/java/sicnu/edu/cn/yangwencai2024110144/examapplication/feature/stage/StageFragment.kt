package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.stage

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PlaybackState
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RepeatMode
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.VisualizerView
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentStageBinding
import sicnu.edu.cn.yangwencai2024110144.examapplication.feature.workshop.WorkshopResult

/**
 * 声场页：全屏画布 + 克制的播放控制。
 * 画布由 B 的 [VisualizerView] 渲染，音频帧来自 A 的 FrameSourceManager；本页负责装配与交互。
 */
class StageFragment : Fragment() {

    private var _binding: FragmentStageBinding? = null
    private val binding get() = requireNotNull(_binding)

    private val viewModel: StageViewModel by viewModels {
        StageViewModel.factory(container)
    }

    private var isSeeking = false
    private var micToggleAfterGrant = false
    private var autoPermissionRequested = false

    /** RECORD_AUDIO：既是麦克风声场的前提，也是 Visualizer 实时频谱的系统要求。 */
    private val requestRecordAudio =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && micToggleAfterGrant) viewModel.toggleMic()
            micToggleAfterGrant = false
            if (!granted && _binding != null) {
                Snackbar.make(binding.root, R.string.stage_mic_permission_hint, Snackbar.LENGTH_LONG).show()
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupChips()
        setupControls()
        setupCanvasGestures()
        setupWorkshopResult()
        observeState()
    }

    /** 手势只产生“换画风/换配色/重置”的意图，具体参数计算全部在 ViewModel。 */
    private fun setupCanvasGestures() {
        binding.stageCanvas.setGestureListener(
            object : VisualizerView.GestureListener {
                override fun onStyleStep(direction: Int) = viewModel.stepStyle(direction)

                override fun onPaletteStep(direction: Int) = viewModel.stepPalette(direction)

                override fun onResetRequested() = viewModel.resetParams()
            }
        )
    }

    private fun setupWorkshopResult() {
        parentFragmentManager.setFragmentResultListener(WorkshopResult.KEY, this) { _, bundle ->
            viewModel.applyPresetById(bundle.getString(WorkshopResult.PRESET_ID))
        }
    }

    private fun setupChips() {
        binding.styleChips.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.chip_style_breathing -> viewModel.applyStyle(VisualStyle.BREATHING_LINE)
                R.id.chip_style_ridge -> viewModel.applyStyle(VisualStyle.SPECTRUM_RIDGE)
                R.id.chip_style_nebula -> viewModel.applyStyle(VisualStyle.PARTICLE_NEBULA)
                R.id.chip_style_halo -> viewModel.applyStyle(VisualStyle.RADIAL_HALO)
                else -> Unit
            }
        }
        binding.paletteChips.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.chip_palette_aurora -> viewModel.applyPalette(PaletteId.AURORA)
                R.id.chip_palette_ember -> viewModel.applyPalette(PaletteId.EMBER)
                R.id.chip_palette_ocean -> viewModel.applyPalette(PaletteId.OCEAN)
                R.id.chip_palette_mono -> viewModel.applyPalette(PaletteId.MONO)
                R.id.chip_palette_neon -> viewModel.applyPalette(PaletteId.NEON)
                else -> Unit
            }
        }
    }

    private fun setupControls() {
        binding.btnPlayPause.setOnClickListener { viewModel.playPause() }
        binding.btnPrev.setOnClickListener { viewModel.previous() }
        binding.btnNext.setOnClickListener { viewModel.next() }
        binding.btnStageDemo.setOnClickListener { viewModel.playDemo() }
        binding.btnShuffle.setOnClickListener { viewModel.toggleShuffle() }
        binding.btnRepeat.setOnClickListener { viewModel.cycleRepeat() }
        binding.btnSleep.setOnClickListener { showSleepTimerDialog() }
        binding.btnStageChoose.setOnClickListener {
            findNavController().navigate(R.id.action_stage_to_library)
        }
        binding.btnWorkshop.setOnClickListener {
            findNavController().navigate(R.id.action_stage_to_workshop)
        }
        binding.btnMic.setOnClickListener {
            if (hasRecordAudioPermission()) {
                viewModel.toggleMic()
            } else {
                micToggleAfterGrant = true
                requestRecordAudio.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        binding.btnCapture.setOnClickListener {
            // 截图由 B 的画布导出 Bitmap，D 侧绑定当前曲目/参数后交给仓储持久化。
            viewModel.capture(binding.stageCanvas.capture())
        }
        binding.stageSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    binding.stagePosition.text = formatTime(progress * 1000L)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isSeeking = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isSeeking = false
                val positionMs = (seekBar?.progress ?: 0) * 1000L
                viewModel.seekTo(positionMs)
            }
        })
    }

    /** 页面 STARTED 才收集状态；STOP 后自动取消收集，避免后台绘制与无效 UI 更新。 */
    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.playbackState.collect(::renderPlayback) }
                launch {
                    viewModel.params.collect { params ->
                        binding.stageCanvas.setParams(params)
                        syncChips(params)
                    }
                }
                launch { viewModel.frames.collect { binding.stageCanvas.submitFrame(it) } }
                launch { viewModel.reducedMotion.collect { binding.stageCanvas.setReducedMotion(it) } }
                launch { viewModel.quality.collect { binding.stageCanvas.setQuality(it) } }
                launch { viewModel.micActive.collect(::renderMicState) }
                launch { viewModel.events.collect(::handleEvent) }
            }
        }
    }

    private fun renderPlayback(state: PlaybackState) {
        binding.stageTrackTitle.text =
            state.current?.title ?: getString(R.string.stage_no_track)
        binding.stageTrackArtist.text =
            state.current?.artist ?: getString(R.string.app_tagline)
        binding.stageEmpty.isVisible = state.current == null

        binding.btnPlayPause.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        )
        binding.btnPlayPause.contentDescription =
            getString(if (state.isPlaying) R.string.stage_pause else R.string.stage_play)

        // 随机/循环的显示完全跟随播放状态，避免界面与播放器不一致。
        binding.btnShuffle.setText(
            if (state.shuffle) R.string.stage_shuffle_on else R.string.stage_shuffle_off
        )
        binding.btnRepeat.setText(
            when (state.repeatMode) {
                RepeatMode.OFF -> R.string.stage_repeat_off
                RepeatMode.ALL -> R.string.stage_repeat_all
                RepeatMode.ONE -> R.string.stage_repeat_one
            }
        )

        binding.stagePosition.text = formatTime(state.positionMs)
        binding.stageDuration.text = formatTime(state.durationMs)
        val durationSeconds = (state.durationMs / 1000L).toInt().coerceAtLeast(1)
        if (binding.stageSeek.max != durationSeconds) {
            binding.stageSeek.max = durationSeconds
        }
        if (!isSeeking) {
            binding.stageSeek.progress = (state.positionMs / 1000L).toInt()
        }
    }

    private fun syncChips(params: VisualParams) {
        val styleChip = when (params.style) {
            VisualStyle.BREATHING_LINE -> R.id.chip_style_breathing
            VisualStyle.SPECTRUM_RIDGE -> R.id.chip_style_ridge
            VisualStyle.PARTICLE_NEBULA -> R.id.chip_style_nebula
            VisualStyle.RADIAL_HALO -> R.id.chip_style_halo
        }
        val paletteChip = when (params.palette) {
            PaletteId.AURORA -> R.id.chip_palette_aurora
            PaletteId.EMBER -> R.id.chip_palette_ember
            PaletteId.OCEAN -> R.id.chip_palette_ocean
            PaletteId.MONO -> R.id.chip_palette_mono
            PaletteId.NEON -> R.id.chip_palette_neon
        }
        if (binding.styleChips.checkedChipId != styleChip) {
            binding.styleChips.check(styleChip)
        }
        if (binding.paletteChips.checkedChipId != paletteChip) {
            binding.paletteChips.check(paletteChip)
        }
    }

    private fun renderMicState(active: Boolean) {
        binding.stageSourceStatus.setText(
            if (active) R.string.stage_source_mic else R.string.stage_source_playing
        )
        binding.btnMic.alpha = if (active) 1f else 0.7f
    }

    private fun handleEvent(event: StageEvent) {
        val message = when (event) {
            StageEvent.CaptureSaved -> R.string.stage_capture_saved
            StageEvent.CaptureFailed -> R.string.stage_capture_failed
            StageEvent.MicBusy -> R.string.stage_mic_unavailable
        }
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
    }

    /** 睡眠定时由播放器内部计时，页面只负责选择分钟数。 */
    private fun showSleepTimerDialog() {
        val labels = arrayOf(
            getString(R.string.stage_sleep_off),
            getString(R.string.stage_sleep_15),
            getString(R.string.stage_sleep_30),
            getString(R.string.stage_sleep_60)
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.stage_sleep_title)
            .setItems(labels) { _, which ->
                if (which == 0) {
                    viewModel.setSleepTimer(null)
                    Snackbar.make(binding.root, R.string.stage_sleep_cancelled, Snackbar.LENGTH_SHORT).show()
                } else {
                    val minutes = when (which) {
                        1 -> 15
                        2 -> 30
                        else -> 60
                    }
                    viewModel.setSleepTimer(minutes)
                    Snackbar.make(
                        binding.root,
                        getString(R.string.stage_sleep_started, minutes),
                        Snackbar.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    override fun onStart() {
        super.onStart()
        viewModel.startFrames()
        // 首次进入声场页申请录音权限，Visualizer 才能输出真实频谱
        if (!hasRecordAudioPermission() && !autoPermissionRequested) {
            autoPermissionRequested = true
            micToggleAfterGrant = false
            requestRecordAudio.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onResume() {
        super.onResume()
        // 从工坊返回时，若保存了新预设则立即应用到画布。
        viewModel.syncLastPreset()
    }

    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    override fun onStop() {
        super.onStop()
        viewModel.stopFrames()
    }

    override fun onDestroyView() {
        binding.stageCanvas.release()
        super.onDestroyView()
        _binding = null
    }
}
