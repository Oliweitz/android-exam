package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.workshop

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.PosterSpec
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.VisualDefaults
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.DialogPresetNameBinding
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentWorkshopBinding
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.ViewParamSliderBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 创作工坊页面（B 负责）：实时预览 + 4 画风 / 5 配色 / 画质 / 6 参数 + 预设与海报。
 * 所有持久化通过 Repository 契约完成，不直接访问数据库或文件。
 */
class WorkshopFragment : Fragment() {

    private var _binding: FragmentWorkshopBinding? = null
    private val binding get() = requireNotNull(_binding)

    private val viewModel: WorkshopViewModel by viewModels {
        WorkshopViewModel.factory(
            container = container,
            presetId = arguments?.getString(ARG_PRESET_ID)
        )
    }

    /**
     * 防止“界面同步 → 控件回调 → 再次修改 ViewModel”的循环：
     * syncControls/renderPresets 改控件时置 true，Chip 监听器直接忽略。
     */
    private var syncingControls = false

    /** 当前已渲染的预设列表，用于跳过重复重建 Chip。 */
    private var presetItems: List<VisualPreset> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWorkshopBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupHeader()
        setupStyleChips()
        setupPaletteChips()
        setupQualityChips()
        setupSliders()
        setupActions()
        observeState()
    }

    /** 页面可见时才跑本地合成预览；切后台立即停止，避免无谓功耗。 */
    override fun onStart() {
        super.onStart()
        viewModel.startPreview()
    }

    override fun onStop() {
        super.onStop()
        viewModel.stopPreview()
    }

    /** 释放画布持有的 shader/离屏位图；ViewBinding 置空防止泄漏 View。 */
    override fun onDestroyView() {
        binding.workshopCanvas.release()
        super.onDestroyView()
        _binding = null
    }

    /** 顶部栏：返回 + 重置参数（只重置视觉参数，不动画质/动效设置）。 */
    private fun setupHeader() {
        binding.btnWorkshopBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnWorkshopReset.setOnClickListener { viewModel.resetParams() }
    }

    /**
     * 画风 Chip：用户点击时写入 ViewModel。
     * `syncingControls` 为 true 表示本次变化来自“参数 → 控件”的同步，必须忽略，
     * 否则会形成“同步控件触发回调再写一遍”的循环。
     */
    private fun setupStyleChips() {
        binding.workshopStyleChips.setOnCheckedStateChangeListener { _, checkedIds ->
            if (syncingControls) return@setOnCheckedStateChangeListener
            when (checkedIds.firstOrNull()) {
                R.id.chip_ws_style_breathing -> viewModel.setStyle(VisualStyle.BREATHING_LINE)
                R.id.chip_ws_style_ridge -> viewModel.setStyle(VisualStyle.SPECTRUM_RIDGE)
                R.id.chip_ws_style_nebula -> viewModel.setStyle(VisualStyle.PARTICLE_NEBULA)
                R.id.chip_ws_style_halo -> viewModel.setStyle(VisualStyle.RADIAL_HALO)
            }
        }
    }

    /** 配色 Chip：与画风 Chip 相同的同步保护逻辑。 */
    private fun setupPaletteChips() {
        binding.workshopPaletteChips.setOnCheckedStateChangeListener { _, checkedIds ->
            if (syncingControls) return@setOnCheckedStateChangeListener
            when (checkedIds.firstOrNull()) {
                R.id.chip_ws_palette_aurora -> viewModel.setPalette(PaletteId.AURORA)
                R.id.chip_ws_palette_ember -> viewModel.setPalette(PaletteId.EMBER)
                R.id.chip_ws_palette_ocean -> viewModel.setPalette(PaletteId.OCEAN)
                R.id.chip_ws_palette_mono -> viewModel.setPalette(PaletteId.MONO)
                R.id.chip_ws_palette_neon -> viewModel.setPalette(PaletteId.NEON)
            }
        }
    }

    /** 画质 Chip：写入全局设置，声场页/工坊同时生效。 */
    private fun setupQualityChips() {
        binding.workshopQualityChips.setOnCheckedStateChangeListener { _, checkedIds ->
            if (syncingControls) return@setOnCheckedStateChangeListener
            when (checkedIds.firstOrNull()) {
                R.id.chip_ws_quality_auto -> viewModel.setQuality(RenderQuality.AUTO)
                R.id.chip_ws_quality_high -> viewModel.setQuality(RenderQuality.HIGH)
                R.id.chip_ws_quality_balanced -> viewModel.setQuality(RenderQuality.BALANCED)
                R.id.chip_ws_quality_performance -> viewModel.setQuality(RenderQuality.PERFORMANCE)
            }
        }
    }

    /** 6 个滑杆统一绑定：范围固定 0..1，步长 0.01，与 VisualParams 的契约一致。 */
    private fun setupSliders() {
        bindSlider(binding.includeSensitivity, WorkshopParam.SENSITIVITY, R.string.workshop_param_sensitivity)
        bindSlider(binding.includeSmoothing, WorkshopParam.SMOOTHING, R.string.workshop_param_smoothing)
        bindSlider(binding.includeDensity, WorkshopParam.DENSITY, R.string.workshop_param_density)
        bindSlider(binding.includeGlow, WorkshopParam.GLOW, R.string.workshop_param_glow)
        bindSlider(binding.includeLineWidth, WorkshopParam.LINE_WIDTH, R.string.workshop_param_line_width)
        bindSlider(binding.includeMotion, WorkshopParam.MOTION, R.string.workshop_param_motion)
    }

    /**
     * 绑定一个参数滑杆。
     *
     * - 拖动中只更新百分比文字，不每一步都写 ViewModel（减少无谓状态更新）；
     * - 只有 `fromUser` 为 true（用户操作，而非程序 setValue）才写入 ViewModel；
     * - 写入前夹取到 0..1，坏数据不会进入渲染层。
     */
    private fun bindSlider(
        include: ViewParamSliderBinding,
        param: WorkshopParam,
        labelRes: Int
    ) {
        include.label.setText(labelRes)
        include.slider.valueFrom = 0f
        include.slider.valueTo = 1f
        include.slider.stepSize = 0.01f
        include.slider.addOnChangeListener { _, value, fromUser ->
            val clamped = value.coerceIn(0f, 1f)
            include.value.text = percentLabel(clamped)
            if (fromUser) viewModel.setParam(param, clamped)
        }
    }

    /** 底部动作：保存（覆盖/新建）、另存为、保存海报。 */
    private fun setupActions() {
        binding.btnWorkshopSave.setOnClickListener { showSaveDialog(createNew = false) }
        binding.btnWorkshopSaveAs.setOnClickListener { showSaveDialog(createNew = true) }
        binding.btnWorkshopPoster.setOnClickListener { capturePoster() }
    }

    /**
     * 页面 STARTED 后统一收集状态，STOP 自动取消：
     * - params → 画布参数 + 控件回显；
     * - frames → 本地合成预览帧；
     * - quality/reducedMotion → 画布预算与无障碍模式；
     * - presetList → 预设 Chip；
     * - editing → 顶部预设名与 Chip 选中态；
     * - events → Snackbar / 回传结果。
     */
    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.params.collect { params ->
                        binding.workshopCanvas.setParams(params)
                        syncControls(params)
                    }
                }
                launch { viewModel.frames.collect { binding.workshopCanvas.submitFrame(it) } }
                launch {
                    viewModel.quality.collect { quality ->
                        binding.workshopCanvas.setQuality(quality)
                        syncQuality(quality)
                    }
                }
                launch {
                    viewModel.reducedMotion.collect { binding.workshopCanvas.setReducedMotion(it) }
                }
                launch { viewModel.presetList.collect(::renderPresets) }
                launch {
                    viewModel.editing.collect { preset ->
                        binding.workshopPresetName.text =
                            preset?.name ?: getString(R.string.workshop_untitled)
                        highlightPreset(preset)
                    }
                }
                launch { viewModel.events.collect(::handleEvent) }
            }
        }
    }

    /**
     * 把 ViewModel 参数回显到控件。
     * 画风/配色 Chip 的修改会触发监听器，所以先置 [syncingControls]；
     * 滑杆用 [setSlider] 带容差写入，避免拖动时的微小差异打断用户操作。
     */
    private fun syncControls(params: VisualParams) {
        syncingControls = true
        binding.workshopStyleChips.check(styleChipId(params.style))
        binding.workshopPaletteChips.check(paletteChipId(params.palette))
        syncingControls = false
        setSlider(binding.includeSensitivity, params.sensitivity)
        setSlider(binding.includeSmoothing, params.smoothing)
        setSlider(binding.includeDensity, params.density)
        setSlider(binding.includeGlow, params.glow)
        setSlider(binding.includeLineWidth, params.lineWidth)
        setSlider(binding.includeMotion, params.motion)
    }

    /**
     * 程序化更新滑杆：差异小于 0.005 时不写 value，防止和用户拖动“打架”；
     * 百分比文字始终更新，保证读数准确。
     */
    private fun setSlider(include: ViewParamSliderBinding, value: Float) {
        if (abs(include.slider.value - value) > 0.005f) {
            include.slider.value = value.coerceIn(0f, 1f)
        }
        include.value.text = percentLabel(value)
    }

    /** 画质 Chip 回显；同样用同步标志避免回调再次写设置。 */
    private fun syncQuality(quality: RenderQuality) {
        syncingControls = true
        binding.workshopQualityChips.check(qualityChipId(quality))
        syncingControls = false
    }

    /** 预设列表变化时重建 Chip；列表内容相同则跳过，避免每次状态更新都重建视图。 */
    private fun renderPresets(presets: List<VisualPreset>) {
        if (presets == presetItems) return
        presetItems = presets
        binding.workshopPresets.removeAllViews()
        for (preset in presets) {
            val chip = Chip(requireContext()).apply {
                id = View.generateViewId()
                text = preset.name
                isCheckable = true
                tag = preset.id
                setOnClickListener { viewModel.applyPreset(preset) }
            }
            binding.workshopPresets.addView(chip)
        }
        highlightPreset(viewModel.editing.value)
    }

    /** 高亮当前编辑预设：用 chip.tag（预设 id）比对，而不是名字，避免同名歧义。 */
    private fun highlightPreset(preset: VisualPreset?) {
        syncingControls = true
        val group = binding.workshopPresets
        for (index in 0 until group.childCount) {
            val chip = group.getChildAt(index) as? Chip ?: continue
            chip.isChecked = chip.tag == preset?.id
        }
        syncingControls = false
    }

    /**
     * 处理 ViewModel 事件：
     * 保存成功时同时回传 FragmentResult，声场页返回后会自动应用新预设。
     */
    private fun handleEvent(event: WorkshopEvent) {
        when (event) {
            is WorkshopEvent.Saved -> {
                parentFragmentManager.setFragmentResult(
                    WorkshopResult.KEY,
                    bundleOf(WorkshopResult.PRESET_ID to event.presetId)
                )
                snack(getString(R.string.workshop_save_success, event.presetName))
            }
            WorkshopEvent.SaveFailed -> snack(getString(R.string.workshop_save_failed))
            WorkshopEvent.PosterSaved -> snack(getString(R.string.workshop_poster_saved))
            WorkshopEvent.PosterFailed -> snack(getString(R.string.workshop_poster_failed))
        }
    }

    /**
     * 保存/另存为对话框。
     *
     * 预填名称：覆盖保存用当前预设名；另存为在名字后加“副本”后缀；
     * 正在编辑内置预设时显示“保存会创建副本”的提示。
     * 名称为空时通过 TextInputLayout 就地报错，不关闭对话框。
     */
    private fun showSaveDialog(createNew: Boolean) {
        val dialogBinding = DialogPresetNameBinding.inflate(layoutInflater)
        val current = viewModel.editing.value
        val suggested = when {
            createNew -> getString(
                R.string.workshop_save_copy_suffix,
                current?.name ?: getString(R.string.workshop_untitled)
            )
            current != null -> current.name
            else -> getString(R.string.workshop_untitled)
        }
        dialogBinding.inputPresetName.setText(suggested)
        dialogBinding.inputPresetName.setSelection(
            dialogBinding.inputPresetName.text?.length ?: 0
        )
        if (!createNew && current?.builtIn == true) {
            dialogBinding.nameHint.isVisible = true
            dialogBinding.nameHint.setText(R.string.workshop_builtin_hint)
        }

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(if (createNew) R.string.workshop_save_as else R.string.workshop_save)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.workshop_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = dialogBinding.inputPresetName.text?.toString()?.trim().orEmpty()
                if (name.isBlank()) {
                    dialogBinding.nameLayout.error = getString(R.string.workshop_name_required)
                    return@setOnClickListener
                }
                dialog.dismiss()
                viewModel.save(name, createNew)
            }
        }
        dialog.show()
    }

    /**
     * 保存 2K 竖版海报。
     *
     * 1. 用当前参数/预设名准备 [PosterSpec]（副标题是“画风 · 配色”）；
     * 2. 调画布的离屏合成，输出 1080×1920 Bitmap；
     * 3. 交给 ViewModel → ArtworkRepository 落盘。
     * 排版本身（字号/位置/截断）在 VisualizerView 内完成，页面不碰 Canvas。
     */
    private fun capturePoster() {
        val params = viewModel.params.value
        val title = viewModel.editing.value?.name ?: getString(R.string.workshop_untitled)
        val spec = PosterSpec(
            title = title,
            subtitle = getString(
                R.string.workshop_poster_subtitle,
                params.style.label,
                params.palette.label
            ),
            meta = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()).format(Date()),
            footer = getString(R.string.workshop_poster_footer)
        )
        val bitmap = binding.workshopCanvas.capturePoster(
            VisualDefaults.POSTER_WIDTH,
            VisualDefaults.POSTER_HEIGHT,
            spec
        )
        viewModel.savePoster(bitmap, title)
    }

    /** 0..1 参数 → “55%”这样的展示文案。 */
    private fun percentLabel(value: Float): String =
        getString(R.string.workshop_param_value, (value.coerceIn(0f, 1f) * 100f).roundToInt())

    /** 参数枚举 → 对应画风 Chip 的资源 id（用于回显选中态）。 */
    private fun styleChipId(style: VisualStyle): Int = when (style) {
        VisualStyle.BREATHING_LINE -> R.id.chip_ws_style_breathing
        VisualStyle.SPECTRUM_RIDGE -> R.id.chip_ws_style_ridge
        VisualStyle.PARTICLE_NEBULA -> R.id.chip_ws_style_nebula
        VisualStyle.RADIAL_HALO -> R.id.chip_ws_style_halo
    }

    /** 配色枚举 → 对应配色 Chip 的资源 id。 */
    private fun paletteChipId(palette: PaletteId): Int = when (palette) {
        PaletteId.AURORA -> R.id.chip_ws_palette_aurora
        PaletteId.EMBER -> R.id.chip_ws_palette_ember
        PaletteId.OCEAN -> R.id.chip_ws_palette_ocean
        PaletteId.MONO -> R.id.chip_ws_palette_mono
        PaletteId.NEON -> R.id.chip_ws_palette_neon
    }

    /** 画质枚举 → 对应画质 Chip 的资源 id。 */
    private fun qualityChipId(quality: RenderQuality): Int = when (quality) {
        RenderQuality.AUTO -> R.id.chip_ws_quality_auto
        RenderQuality.HIGH -> R.id.chip_ws_quality_high
        RenderQuality.BALANCED -> R.id.chip_ws_quality_balanced
        RenderQuality.PERFORMANCE -> R.id.chip_ws_quality_performance
    }

    /** 页面内统一短提示。 */
    private fun snack(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
    }

    private companion object {
        /** 导航参数名：工坊可直接打开某个预设。 */
        const val ARG_PRESET_ID = "presetId"
    }
}
