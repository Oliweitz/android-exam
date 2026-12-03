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
 * 播放声场**三级降级**管理：Visualizer → PCM 直采 → Fallback。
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

    private val appContext = context.applicationContext

    // ---- 播放路径三级源 ----
    private val visualizerSource = VisualizerFrameSource(scope)
    private val pcmSource = PcmCaptureSource(scope)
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

    /** 给 Visualizer 绑定 audio session id（ExoPlayer 准备好后调用） */
    fun attachAudioSession(sessionId: Int) {
        pendingSessionId = sessionId
        visualizerSource.attach(sessionId)
    }

    /** 切到麦克风模式（由 AudioSourceArbiter 触发） */
    fun switchToMic() {
        if (!isMicMode) throw IllegalStateException("not a mic-mode manager")
        stopActive()
        active = micSource
        active?.start()
    }

    /** 切回播放声场（由 AudioSourceArbiter 触发） */
    fun switchToPlayback() {
        if (isMicMode) throw IllegalStateException("not a playback-mode manager")
        stopActive()
        active = selectPlaybackSource()
        active?.start()
    }

    override fun start() {
        if (running) return
        running = true
        if (isMicMode) {
            active = micSource
        } else {
            active = selectPlaybackSource()
        }
        active?.start()

        // 转发帧
        forwardJob = scope.launch {
            while (isActive && running) {
                val a = active
                if (a != null) {
                    val f = a.frames.value
                    _frames.value = f
                }
                Thread.sleep(16) // ~60Hz 转发
            }
        }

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

    override fun stop() {
        running = false
        probeJob?.cancel()
        probeJob = null
        forwardJob?.cancel()
        forwardJob = null
        stopActive()
    }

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

    private fun reProbePlaybackSource() {
        // 用户中途授予录音权限时，Visualizer 之前绑定失败，这里重新尝试
        if (!visualizerSource.isAvailable && pendingSessionId > 0) {
            visualizerSource.attach(pendingSessionId)
        }
        val best = selectPlaybackSource()
        if (best !== active) {
            stopActive()
            active = best
            active?.start()
        }
    }

    /** 暴露给 PlaybackController：PCM 直采要往这里 push 数据 */
    fun pushPcmSamples(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        pcmSource.pushSamples(samples, offset, length)
    }
}
