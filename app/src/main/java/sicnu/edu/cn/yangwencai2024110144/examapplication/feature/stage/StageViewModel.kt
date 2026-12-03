package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.stage

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.AppContainer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioFrameSource
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceArbiter
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceType
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.PlaybackController
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.PresetRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.SettingsRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.CaptureMeta
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PlaybackState
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RepeatMode
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle

sealed interface StageEvent {
    data object CaptureSaved : StageEvent
    data object CaptureFailed : StageEvent
    data object MicBusy : StageEvent
}

/**
 * 声场页装配层：把播放状态、音频帧、预设与截图串起来。
 * 不直接改任何模块内部状态，只调用契约方法。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StageViewModel(
    private val playback: PlaybackController,
    private val playbackFrames: AudioFrameSource,
    private val micFrames: AudioFrameSource,
    private val arbiter: AudioSourceArbiter,
    private val presets: PresetRepository,
    private val artworks: ArtworkRepository,
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle
) : ViewModel() {

    val playbackState: StateFlow<PlaybackState> = playback.state

    // 画风/配色写入 SavedStateHandle：旋转屏幕或进程重建后仍保持用户当前选择。
    private val _params = MutableStateFlow(
        VisualParams(
            style = savedState.get<String>(KEY_STYLE)
                ?.let { runCatching { VisualStyle.valueOf(it) }.getOrNull() }
                ?: VisualStyle.BREATHING_LINE,
            palette = savedState.get<String>(KEY_PALETTE)
                ?.let { runCatching { PaletteId.valueOf(it) }.getOrNull() }
                ?: PaletteId.AURORA
        )
    )
    val params: StateFlow<VisualParams> = _params.asStateFlow()

    val micActive: StateFlow<Boolean> = arbiter.active
        .map { it == AudioSourceType.MIC }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    // 仲裁器决定当前音源，画布只消费一路帧；切到麦克风时自动换源，避免双源串音。
    val frames: StateFlow<AudioFrame?> = arbiter.active
        .flatMapLatest { active ->
            if (active == AudioSourceType.MIC) micFrames.frames else playbackFrames.frames
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val reducedMotion: StateFlow<Boolean> = settings.settings
        .map { it.reducedMotion }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val quality: StateFlow<RenderQuality> = settings.settings
        .map { it.quality }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RenderQuality.AUTO)

    private val _events = MutableSharedFlow<StageEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<StageEvent> = _events.asSharedFlow()

    init {
        // 首次进入恢复上次使用的预设；SavedState 已有选择时不覆盖用户当前画风。
        viewModelScope.launch {
            if (savedState.get<String>(KEY_STYLE) != null) return@launch
            val lastPresetId = settings.settings.value.lastPresetId
            val preset = lastPresetId?.let { presets.get(it) }
                ?: presets.observeAll().first().firstOrNull()
            if (preset != null) applyPreset(preset)
        }
    }

    private var framesRequested = false

    /** 页面可见时才产生帧；退回后台立刻停掉，避免无谓功耗。 */
    fun startFrames() {
        framesRequested = true
        if (arbiter.active.value == AudioSourceType.MIC) {
            micFrames.start()
        } else {
            playbackFrames.start()
        }
    }

    fun stopFrames() {
        framesRequested = false
        playbackFrames.stop()
        micFrames.stop()
    }

    fun applyStyle(style: VisualStyle) = applyParams(_params.value.copy(style = style))

    fun applyPalette(palette: PaletteId) = applyParams(_params.value.copy(palette = palette))

    /** 画布手势：左右切换画风。 */
    fun stepStyle(direction: Int) {
        val styles = VisualStyle.entries
        val index = styles.indexOf(_params.value.style)
        val next = ((index + direction) % styles.size + styles.size) % styles.size
        applyStyle(styles[next])
    }

    /** 画布手势：上下切换配色。 */
    fun stepPalette(direction: Int) {
        val palettes = PaletteId.entries
        val index = palettes.indexOf(_params.value.palette)
        val next = ((index + direction) % palettes.size + palettes.size) % palettes.size
        applyPalette(palettes[next])
    }

    /** 画布手势：双击回到默认视觉。 */
    fun resetParams() = applyParams(VisualParams())

    fun applyPreset(preset: VisualPreset) {
        savedState[KEY_SYNCED_PRESET] = preset.id
        applyParams(preset.params)
    }

    fun applyPresetById(id: String?) {
        if (id.isNullOrBlank()) return
        viewModelScope.launch {
            val preset = presets.get(id) ?: return@launch
            applyPreset(preset)
        }
    }

    /**
     * 工坊保存预设后会写入 lastPresetId；本页回到前台时若发现新预设则应用。
     * 用 SavedStateHandle 记录已同步 id，避免旋转/手动切画风后被反复覆盖。
     */
    fun syncLastPreset() {
        val id = settings.settings.value.lastPresetId ?: return
        if (id == savedState.get<String>(KEY_SYNCED_PRESET)) return
        applyPresetById(id)
    }

    fun playPause() = playback.playPause()

    fun next() = playback.next()

    fun previous() = playback.previous()

    fun seekTo(positionMs: Long) = playback.seekTo(positionMs)

    /** 随机开关直接反映播放状态，UI 不另外维护一份。 */
    fun toggleShuffle() = playback.setShuffle(!playback.state.value.shuffle)

    /** 循环模式按“关闭 → 列表 → 单曲 → 关闭”循环切换。 */
    fun cycleRepeat() {
        val next = when (playback.state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        playback.setRepeatMode(next)
    }

    /** 睡眠定时由播放器内部执行；传 null 表示取消。 */
    fun setSleepTimer(minutes: Int?) = playback.setSleepTimer(minutes)

    fun playDemo() {
        // 演示曲随 APK 打包，不依赖音乐权限或用户曲库
        releaseMic()
        playback.setQueue(listOf(Track.demo()), 0)
    }

    fun toggleMic() {
        if (arbiter.active.value == AudioSourceType.MIC) {
            releaseMic()
            return
        }
        if (arbiter.request(AudioSourceType.MIC)) {
            // 麦克风独占：暂停播放并停掉播放帧源，避免双源串音与啸叫
            if (playback.state.value.isPlaying) playback.playPause()
            playbackFrames.stop()
            micFrames.start()
        } else {
            _events.tryEmit(StageEvent.MicBusy)
        }
    }

    /** 把画布 Bitmap 与播放上下文交给仓储落盘，成功/失败通过事件回传页面提示。 */
    fun capture(bitmap: Bitmap?) {
        if (bitmap == null) {
            _events.tryEmit(StageEvent.CaptureFailed)
            return
        }
        viewModelScope.launch {
            runCatching {
                val state = playback.state.value
                artworks.capture(
                    bitmap,
                    CaptureMeta(
                        title = state.current?.title ?: "无声之绘",
                        presetId = null,
                        params = _params.value,
                        track = state.current,
                        positionMs = state.positionMs
                    )
                )
            }.onSuccess {
                _events.tryEmit(StageEvent.CaptureSaved)
            }.onFailure {
                _events.tryEmit(StageEvent.CaptureFailed)
            }
        }
    }

    private fun releaseMic() {
        micFrames.stop()
        arbiter.release(AudioSourceType.MIC)
        // 页面仍可见时恢复播放帧源
        if (framesRequested) playbackFrames.start()
    }

    /** 参数统一夹取后再写入状态，坏数据不允许进入渲染层。 */
    private fun applyParams(newParams: VisualParams) {
        val clamped = newParams.clamped()
        _params.value = clamped
        savedState[KEY_STYLE] = clamped.style.name
        savedState[KEY_PALETTE] = clamped.palette.name
    }

    /** 页面销毁时停帧并释放麦克风，防止后台继续占用音频源。 */
    override fun onCleared() {
        super.onCleared()
        playbackFrames.stop()
        micFrames.stop()
        arbiter.release(AudioSourceType.MIC)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val KEY_STYLE = "stage_style"
        private const val KEY_PALETTE = "stage_palette"
        private const val KEY_SYNCED_PRESET = "stage_synced_preset"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                StageViewModel(
                    playback = container.playback,
                    playbackFrames = container.playbackFrames,
                    micFrames = container.micFrames,
                    arbiter = container.audioArbiter,
                    presets = container.presets,
                    artworks = container.artworks,
                    settings = container.settings,
                    savedState = createSavedStateHandle()
                )
            }
        }
    }
}
