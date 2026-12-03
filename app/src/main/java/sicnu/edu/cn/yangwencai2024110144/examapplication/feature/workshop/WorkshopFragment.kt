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

    private var syncingControls = false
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

    override fun onStart() {
        super.onStart()
        viewModel.startPreview()
    }

    override fun onStop() {
        super.onStop()
        viewModel.stopPreview()
    }

    override fun onDestroyView() {
        binding.workshopCanvas.release()
        super.onDestroyView()
        _binding = null
    }

    private fun setupHeader() {
        binding.btnWorkshopBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnWorkshopReset.setOnClickListener { viewModel.resetParams() }
    }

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

    private fun setupSliders() {
        bindSlider(binding.includeSensitivity, WorkshopParam.SENSITIVITY, R.string.workshop_param_sensitivity)
        bindSlider(binding.includeSmoothing, WorkshopParam.SMOOTHING, R.string.workshop_param_smoothing)
        bindSlider(binding.includeDensity, WorkshopParam.DENSITY, R.string.workshop_param_density)
        bindSlider(binding.includeGlow, WorkshopParam.GLOW, R.string.workshop_param_glow)
        bindSlider(binding.includeLineWidth, WorkshopParam.LINE_WIDTH, R.string.workshop_param_line_width)
        bindSlider(binding.includeMotion, WorkshopParam.MOTION, R.string.workshop_param_motion)
    }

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

    private fun setupActions() {
        binding.btnWorkshopSave.setOnClickListener { showSaveDialog(createNew = false) }
        binding.btnWorkshopSaveAs.setOnClickListener { showSaveDialog(createNew = true) }
        binding.btnWorkshopPoster.setOnClickListener { capturePoster() }
    }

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

    private fun setSlider(include: ViewParamSliderBinding, value: Float) {
        if (abs(include.slider.value - value) > 0.005f) {
            include.slider.value = value.coerceIn(0f, 1f)
        }
        include.value.text = percentLabel(value)
    }

    private fun syncQuality(quality: RenderQuality) {
        syncingControls = true
        binding.workshopQualityChips.check(qualityChipId(quality))
        syncingControls = false
    }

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

    private fun highlightPreset(preset: VisualPreset?) {
        syncingControls = true
        val group = binding.workshopPresets
        for (index in 0 until group.childCount) {
            val chip = group.getChildAt(index) as? Chip ?: continue
            chip.isChecked = chip.tag == preset?.id
        }
        syncingControls = false
    }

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

    private fun percentLabel(value: Float): String =
        getString(R.string.workshop_param_value, (value.coerceIn(0f, 1f) * 100f).roundToInt())

    private fun styleChipId(style: VisualStyle): Int = when (style) {
        VisualStyle.BREATHING_LINE -> R.id.chip_ws_style_breathing
        VisualStyle.SPECTRUM_RIDGE -> R.id.chip_ws_style_ridge
        VisualStyle.PARTICLE_NEBULA -> R.id.chip_ws_style_nebula
        VisualStyle.RADIAL_HALO -> R.id.chip_ws_style_halo
    }

    private fun paletteChipId(palette: PaletteId): Int = when (palette) {
        PaletteId.AURORA -> R.id.chip_ws_palette_aurora
        PaletteId.EMBER -> R.id.chip_ws_palette_ember
        PaletteId.OCEAN -> R.id.chip_ws_palette_ocean
        PaletteId.MONO -> R.id.chip_ws_palette_mono
        PaletteId.NEON -> R.id.chip_ws_palette_neon
    }

    private fun qualityChipId(quality: RenderQuality): Int = when (quality) {
        RenderQuality.AUTO -> R.id.chip_ws_quality_auto
        RenderQuality.HIGH -> R.id.chip_ws_quality_high
        RenderQuality.BALANCED -> R.id.chip_ws_quality_balanced
        RenderQuality.PERFORMANCE -> R.id.chip_ws_quality_performance
    }

    private fun snack(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
    }

    private companion object {
        const val ARG_PRESET_ID = "presetId"
    }
}
