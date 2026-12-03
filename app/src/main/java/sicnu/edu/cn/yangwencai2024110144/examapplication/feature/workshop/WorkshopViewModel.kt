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

/**
 * 工坊的一次性事件。页面只负责弹 Snackbar/回传结果，业务结果由 ViewModel 判定。
 */
sealed interface WorkshopEvent {
    /** 预设保存成功；[presetId] 会回传给声场页自动应用。 */
    data class Saved(val presetId: String, val presetName: String) : WorkshopEvent

    /** 预设保存失败（仓储异常）。 */
    data object SaveFailed : WorkshopEvent

    /** 海报已写入作品仓储。 */
    data object PosterSaved : WorkshopEvent

    /** 海报生成或落盘失败。 */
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

    /** 当前编辑中的参数；工坊画布与滑杆都观察它。 */
    val params = MutableStateFlow(VisualParams())

    /** 当前正在编辑的预设；null 表示“未命名/新预设”。 */
    val editing = MutableStateFlow<VisualPreset?>(null)

    /** 预设列表（仓储 Flow）；页面据此渲染预设 Chip。 */
    val presetList: StateFlow<List<VisualPreset>> = presets.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** 画质来自全局设置，工坊与声场页共享同一份值。 */
    val quality: StateFlow<RenderQuality> = settings.settings
        .map { it.quality }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RenderQuality.AUTO)

    /** 减少动效来自全局设置；工坊预览也会遵守。 */
    val reducedMotion: StateFlow<Boolean> = settings.settings
        .map { it.reducedMotion }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** 预览帧：由本地合成器按 32ms 节拍生成，不依赖播放权限。 */
    val frames = MutableStateFlow<AudioFrame?>(null)

    private val _events = MutableSharedFlow<WorkshopEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<WorkshopEvent> = _events.asSharedFlow()

    /** 预览帧循环任务；页面 START/STOP 时启停，避免后台空转。 */
    private var previewJob: Job? = null

    /** 合成预览的相位；每帧递增，驱动波形/频谱的周期性变化。 */
    private var previewPhase = 0f

    init {
        // 优先恢复导航参数指定的预设，其次上次使用的预设，最后第一个可用预设。
        loadInitialPreset()
    }

    /** 载入一个预设：记录“正在编辑谁”，并把参数夹取后写入状态。 */
    fun applyPreset(preset: VisualPreset) {
        editing.value = preset
        params.value = preset.params.clamped()
    }

    /** 切换画风；只改一个字段，其余参数保留。 */
    fun setStyle(style: VisualStyle) {
        update { it.copy(style = style) }
    }

    /** 切换配色；只改一个字段，其余参数保留。 */
    fun setPalette(palette: PaletteId) {
        update { it.copy(palette = palette) }
    }

    /** 滑杆回调：单点更新并夹取；预览画布会在下一帧自动应用。 */
    fun setParam(param: WorkshopParam, value: Float) {
        update { it.withParam(param, value) }
    }

    /** 重置为默认视觉参数（不改画质/动效等全局设置）。 */
    fun resetParams() {
        update { VisualParams() }
    }

    /** 修改全局画质设置；设置仓储会把新值广播给声场/工坊。 */
    fun setQuality(quality: RenderQuality) {
        settings.setQuality(quality)
    }

    /**
     * 启动本地合成预览。
     *
     * 以 32ms 的节拍生成 AudioFrame（约 31fps），比屏幕帧率低一点，
     * 既足够让滑杆反馈顺滑，也避免在工坊页产生不必要的功耗。
     * 重复调用是幂等的。
     */
    fun startPreview() {
        if (previewJob?.isActive == true) return
        previewJob = viewModelScope.launch {
            while (isActive) {
                frames.value = nextPreviewFrame()
                delay(PREVIEW_FRAME_MS)
            }
        }
    }

    /** 停止预览并清空最后一帧，避免页面离开后画布继续持有音频快照。 */
    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        frames.value = null
    }

    /**
     * 保存预设。
     *
     * 规则：
     * - 名称为空时回落到 [DEFAULT_NAME]，避免出现无名预设；
     * - “另存为”（[createNew]）永远生成新 UUID；
     * - 正在编辑内置预设时，保存也会生成自定义副本（内置预设只读）；
     * - 编辑自定义预设且非另存为时，原地更新 name/params/updatedAt。
     *
     * 成功后把新 id 写入全局 lastPresetId，并发出 [WorkshopEvent.Saved]，
     * 页面据此 Snackbar + 回传 FragmentResult 给声场页。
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

    /**
     * 把工坊画布导出的海报 Bitmap 交给作品仓储落盘。
     *
     * 这里不直接写文件：只组装 [CaptureMeta]（标题、当前预设、参数、无音轨、位置 0），
     * 由 C 的 ArtworkRepository 负责原图/缩略图/数据库。Bitmap 为 null 说明离屏渲染失败，
     * 直接发失败事件，不进入协程。
     */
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

    /**
     * 恢复初始预设，优先级：
     * 1. 导航参数 [presetId]（从作品详情/深链进入时指定）；
     * 2. 全局 lastPresetId（用户上次在工坊保存/应用的预设）；
     * 3. 预设列表里的第一个（通常为内置预设）。
     * 三者都没有时保持默认参数，页面显示“未命名”。
     */
    private fun loadInitialPreset() {
        viewModelScope.launch {
            val target = presetId?.let { presets.get(it) }
                ?: settings.settings.value.lastPresetId?.let { presets.get(it) }
                ?: presets.observeAll().first().firstOrNull()
            if (target != null) applyPreset(target)
        }
    }

    /** 统一入口：先变换再夹取，保证任何路径（滑杆/画风/配色/重置）的参数都合法。 */
    private fun update(transform: (VisualParams) -> VisualParams) {
        params.value = transform(params.value).clamped()
    }

    /**
     * 合成一帧“演示用”音频数据。
     *
     * 为什么不用真实播放：工坊可能在没有音乐权限、没有播放任务的场景打开，
     * 滑杆仍需要即时反馈。这里用确定性的相位函数合成：
     * - level：两条低频正弦叠加，缓慢起伏；
     * - waveform：三条不同频率正弦 + 半波包络，两端衰减，像一段真实波形；
     * - spectrum：低频更强、高频衰减，并带缓慢摆动；
     * - beat：每 2.4 个相位单位触发一次，用来演示节拍脉冲。
     *
     * 每帧都新建数组（约 31fps），这是工坊预览的可接受开销；
     * 真正的高频渲染路径（声场）不会走这里。
     */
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

    /** ViewModel 销毁时确保预览协程停止，避免离开页面后继续合成帧。 */
    override fun onCleared() {
        super.onCleared()
        stopPreview()
    }

    companion object {
        /** 未命名预设/海报的兜底名称。 */
        const val DEFAULT_NAME = "我的声绘"

        /** Flow 订阅停止后保留 5 秒缓存，旋转屏幕时不闪断。 */
        private const val STOP_TIMEOUT_MS = 5_000L

        /** 预览帧间隔（约 31fps）。 */
        private const val PREVIEW_FRAME_MS = 32L

        private const val TWO_PI = 6.2831855f

        /** ViewModel 工厂：从 AppContainer 取仓储，并接收导航传入的 presetId。 */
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
