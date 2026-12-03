package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame

/**
 * 播放声场**三级降级**管理：PCM 直采 → Visualizer → 合成降级。
 *
 * 这是最终交付给 AppContainer 的 playbackFrames 实现——
 * AppContainer 应该实例化它，而不是直接用 VisualizerFrameSource。
 *
 * 用法：
 * ```
 * val playbackFrames = FrameSourceManager(context, scope, mode = FrameMode.PLAYBACK)
 * playbackFrames.attachAudioSession(player.audioSessionId())
 * playbackFrames.start()
 * ```
 * 内部会自动选最高优先级的可用源，每隔 [healthCheckIntervalMs] 重新探测一次。
 */
class FrameSourceManager(
    context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val mode: FrameMode = FrameMode.PLAYBACK,
    private val healthCheckIntervalMs: Long = 5_000L,
) : AudioFrameSource {

    enum class FrameMode { PLAYBACK, MICROPHONE }

    // ---- 播放路径三级源（按优先级从高到低） ----
    private val visualizerSource = VisualizerFrameSource(scope)
    private val pcmSource = PcmCaptureSource(scope) {
        // 首帧真实 PCM 到达时立即从 Visualizer/Fallback 切到 PCM，不必等下一次健康检查
        scope.launch { reProbePlaybackSource() }
    }
    private val fallbackSource = FallbackFrameSource(scope)

    // ---- 麦克风源（独立，不走三级降级） ----
    private val micSource = MicFrameSource(scope)

    /** 当前正在使用的源 */
    @Volatile private var active: AudioFrameSource? = null

    /** Visualizer 需要先 attach audio session id 才可用 */
    @Volatile private var pendingSessionId: Int = -1

    /** 输出帧——从活跃源转发过来 */
    private val _frames = MutableStateFlow<AudioFrame?>(AudioFrame.EMPTY)
    override val frames: StateFlow<AudioFrame?> = _frames.asStateFlow()

    @Volatile private var running: Boolean = false
    private var probeJob: Job? = null
    private var forwardJob: Job? = null

    val isMicMode: Boolean
        get() = mode == FrameMode.MICROPHONE

    override val isAvailable: Boolean
        get() = if (isMicMode) true else active?.isAvailable ?: false

    /** 当前活跃源的 BPM 估算（数据不足返回 null），供诊断面板使用 */
    val bpm: Float?
        get() = (active as? BaseAudioFrameSource)?.currentBpm()

    /** 给 Visualizer 绑定 audio session id（ExoPlayer 准备好后调用） */
    fun attachAudioSession(sessionId: Int) {
        pendingSessionId = sessionId
        visualizerSource.attach(sessionId)
    }

    /** 切到麦克风模式（由 AudioSourceArbiter 触发） */
    @Synchronized
    fun switchToMic() {
        if (!isMicMode) throw IllegalStateException("not a mic-mode manager")
        stopActive()
        active = micSource
        active?.start()
        forwardFrom(active)
    }

    /** 切回播放声场（由 AudioSourceArbiter 触发） */
    @Synchronized
    fun switchToPlayback() {
        if (isMicMode) throw IllegalStateException("not a playback-mode manager")
        stopActive()
        active = selectPlaybackSource()
        active?.start()
        forwardFrom(active)
    }

    /**
     * 启动帧源：
     * 1. 按模式（播放 / 麦克风）选出当前活跃源并启动；
     * 2. 把活跃源的每一帧直接转发到本类的 StateFlow；
     * 3. 播放模式下每 5 秒做一次健康检查，源可用性变化时自动切换。
     */
    @Synchronized
    override fun start() {
        if (running) return
        running = true
        if (isMicMode) {
            active = micSource
        } else {
            active = selectPlaybackSource()
        }
        active?.start()
        forwardFrom(active)

        // 健康检查：定期探测 Visualizer 是否变可用（切歌 / 权限变化后）
        if (!isMicMode) {
            probeJob = scope.launch {
                while (isActive && running) {
                    delay(healthCheckIntervalMs)
                    reProbePlaybackSource()
                }
            }
        }
    }

    @Synchronized
    override fun stop() {
        running = false
        probeJob?.cancel()
        probeJob = null
        forwardJob?.cancel()
        forwardJob = null
        stopActive()
    }

    /**
     * 选择当前可用的最高优先级播放源。
     * PCM 直采尚未接入时 isAvailable 为 false，会自动落到 Visualizer；
     * Visualizer 在无录音权限 / 模拟器上不可用时再落到合成降级源。
     */
    private fun selectPlaybackSource(): AudioFrameSource {
        // 优先级：PCM 直采 > Visualizer > Fallback
        return when {
            pcmSource.isAvailable -> pcmSource
            visualizerSource.isAvailable -> visualizerSource
            else -> fallbackSource
        }
    }

    private fun stopActive() {
        active?.stop()
        active = null
    }

    /**
     * 定时健康检查：用户中途授予录音权限、或切歌重建音频会话后，
     * Visualizer 可能从不可用变为可用，这里重新绑定并切换源。
     */
    @Synchronized
    private fun reProbePlaybackSource() {
        // 页面不可见时帧源是停的，此时切换源没有意义，等下次 start() 再选
        if (!running) return
        // 用户中途授予录音权限时，Visualizer 之前绑定失败，这里重新尝试
        if (!visualizerSource.isAvailable && pendingSessionId > 0) {
            visualizerSource.attach(pendingSessionId)
        }
        val best = selectPlaybackSource()
        if (best !== active) {
            stopActive()
            active = best
            active?.start()
            forwardFrom(active)
        }
    }

    /**
     * 把活跃源的帧直接转发到本类 StateFlow。
     *
     * 旧实现每 16ms 轮询一次 `active.frames.value`，与音频源自身的 ~60Hz 生产节拍
     * 互相拍频：有时同一帧被转发两次、有时两帧只来得及转发一帧，
     * 画布上的波形形状就会偶尔“跳一格”。
     *
     * 直接 collect 源的 StateFlow 后，每个新帧恰好转发一次，延迟更低也更均匀。
     */
    private fun forwardFrom(source: AudioFrameSource?) {
        forwardJob?.cancel()
        forwardJob = null
        if (source == null) return
        forwardJob = scope.launch {
            source.frames.collect { frame -> _frames.value = frame }
        }
    }

    /** 暴露给 PlaybackController：PCM 直采要往这里 push 数据 */
    fun pushPcmSamples(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        pcmSource.pushSamples(samples, offset, length)
    }
}
