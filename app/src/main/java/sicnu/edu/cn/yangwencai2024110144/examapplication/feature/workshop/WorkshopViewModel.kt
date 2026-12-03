package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.workshop

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.AppContainer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.PresetRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.SettingsRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.CaptureMeta
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin

sealed interface WorkshopEvent {
    data class Saved(val presetId: String, val presetName: String) : WorkshopEvent
    data object SaveFailed : WorkshopEvent
    data object PosterSaved : WorkshopEvent
    data object PosterFailed : WorkshopEvent
}

/**
 * 创作工坊：参数/画风/配色/预设 + 实时预览 + 海报落盘。
 *
 * 预览使用本地合成的确定性音频帧（不依赖播放权限），滑杆一动手就能看到反馈；
 * 真正落盘仍走 C 的 Repository，B 不直接碰数据库/文件。
 */
class WorkshopViewModel(
    private val presets: PresetRepository,
    private val artworks: ArtworkRepository,
    private val settings: SettingsRepository,
    private val presetId: String?
) : ViewModel() {

    val params = MutableStateFlow(VisualParams())
    val editing = MutableStateFlow<VisualPreset?>(null)

    val presetList: StateFlow<List<VisualPreset>> = presets.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val quality: StateFlow<RenderQuality> = settings.settings
        .map { it.quality }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RenderQuality.AUTO)

    val reducedMotion: StateFlow<Boolean> = settings.settings
        .map { it.reducedMotion }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val frames = MutableStateFlow<AudioFrame?>(null)

    private val _events = MutableSharedFlow<WorkshopEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<WorkshopEvent> = _events.asSharedFlow()

    private var previewJob: Job? = null
    private var previewPhase = 0f

    init {
        loadInitialPreset()
    }

    fun applyPreset(preset: VisualPreset) {
        editing.value = preset
        params.value = preset.params.clamped()
    }

    fun setStyle(style: VisualStyle) {
        update { it.copy(style = style) }
    }

    fun setPalette(palette: PaletteId) {
        update { it.copy(palette = palette) }
    }

    fun setParam(param: WorkshopParam, value: Float) {
        update { it.withParam(param, value) }
    }

    fun resetParams() {
        update { VisualParams() }
    }

    fun setQuality(quality: RenderQuality) {
        settings.setQuality(quality)
    }

    fun startPreview() {
        if (previewJob?.isActive == true) return
        previewJob = viewModelScope.launch {
            while (isActive) {
                frames.value = nextPreviewFrame()
                delay(PREVIEW_FRAME_MS)
            }
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        frames.value = null
    }

    /**
     * 保存规则：内置预设只读，保存会生成自定义副本；自定义预设原地覆盖。
     * [createNew] 为“另存为”，永远生成新 id。
     */
    fun save(name: String, createNew: Boolean) {
        val trimmed = name.trim().ifBlank { DEFAULT_NAME }
        viewModelScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val current = editing.value
                val preset = if (createNew || current == null || current.builtIn) {
                    VisualPreset(
                        id = UUID.randomUUID().toString(),
                        name = trimmed,
                        params = params.value.clamped(),
                        builtIn = false,
                        createdAt = now,
                        updatedAt = now
                    )
                } else {
                    current.copy(
                        name = trimmed,
                        params = params.value.clamped(),
                        updatedAt = now
                    )
                }
                presets.save(preset)
                preset
            }.onSuccess { preset ->
                editing.value = preset
                params.value = preset.params
                settings.setLastPresetId(preset.id)
                _events.tryEmit(WorkshopEvent.Saved(preset.id, preset.name))
            }.onFailure {
                _events.tryEmit(WorkshopEvent.SaveFailed)
            }
        }
    }

    fun savePoster(bitmap: Bitmap?, title: String) {
        if (bitmap == null) {
            _events.tryEmit(WorkshopEvent.PosterFailed)
            return
        }
        viewModelScope.launch {
            runCatching {
                artworks.capture(
                    bitmap,
                    CaptureMeta(
                        title = title.ifBlank { DEFAULT_NAME },
                        presetId = editing.value?.id,
                        params = params.value,
                        track = null,
                        positionMs = 0L
                    )
                )
            }.onSuccess {
                _events.tryEmit(WorkshopEvent.PosterSaved)
            }.onFailure {
                _events.tryEmit(WorkshopEvent.PosterFailed)
            }
        }
    }

    private fun loadInitialPreset() {
        viewModelScope.launch {
            val target = presetId?.let { presets.get(it) }
                ?: settings.settings.value.lastPresetId?.let { presets.get(it) }
                ?: presets.observeAll().first().firstOrNull()
            if (target != null) applyPreset(target)
        }
    }

    private fun update(transform: (VisualParams) -> VisualParams) {
        params.value = transform(params.value).clamped()
    }

    private fun nextPreviewFrame(): AudioFrame {
        previewPhase += 0.05f
        val level = (
            0.40f +
                0.24f * sin(previewPhase * 1.3f) +
                0.08f * sin(previewPhase * 3.7f)
            ).coerceIn(0f, 1f)
        val waveform = FloatArray(AudioFrame.WAVEFORM_SIZE) { i ->
            val x = i / AudioFrame.WAVEFORM_SIZE.toFloat()
            val envelope = sin(PI * x).toFloat()
            val value = sin((6f * x + previewPhase) * TWO_PI) * 0.58f +
                sin((13f * x - previewPhase * 0.7f) * TWO_PI) * 0.24f +
                sin(previewPhase * 7.7f + i * 0.51f) * 0.10f
            (value * envelope * level).coerceIn(-1f, 1f)
        }
        val spectrum = FloatArray(AudioFrame.SPECTRUM_SIZE) { i ->
            val falloff = 1f / (1f + i * 0.10f)
            val wobble = 0.5f + 0.5f * sin(previewPhase * 1.9f + i * 0.35f).toFloat()
            (falloff * wobble * (0.30f + level * 0.70f)).coerceIn(0f, 1f)
        }
        val beat = previewPhase % 2.4f < 0.12f
        return AudioFrame(
            waveform = waveform,
            spectrum = spectrum,
            level = level,
            beat = beat,
            capturedAtMs = SystemClock.elapsedRealtime()
        )
    }

    override fun onCleared() {
        super.onCleared()
        stopPreview()
    }

    companion object {
        const val DEFAULT_NAME = "我的声绘"

        private const val STOP_TIMEOUT_MS = 5_000L
        private const val PREVIEW_FRAME_MS = 32L
        private const val TWO_PI = 6.2831855f

        fun factory(
            container: AppContainer,
            presetId: String?
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                WorkshopViewModel(
                    presets = container.presets,
                    artworks = container.artworks,
                    settings = container.settings,
                    presetId = presetId
                )
            }
        }
    }
}
