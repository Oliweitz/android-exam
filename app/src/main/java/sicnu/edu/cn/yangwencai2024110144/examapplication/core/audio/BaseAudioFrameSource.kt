package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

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
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp.AudioAnalysisPipeline
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame

/**
 * 音频帧源公共基类。负责：
 *   - 统一的 StateFlow<AudioFrame?> 输出
 *   - 统一的 start/stop 生命周期
 *   - 产出线程（~60Hz 节拍），子类只需实现 [produceSample] 喂管线
 *   - 自动资源释放
 *
 * 每个帧源**独占一条分析管线**，避免播放路径与麦克风路径互相污染
 * 频谱平滑 / onset 历史（两条路径可能先后切换，共享管线会残留旧状态）。
 */
abstract class BaseAudioFrameSource(
    scope: CoroutineScope? = null,
) : AudioFrameSource {

    protected val scope: CoroutineScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _frames = MutableStateFlow<AudioFrame?>(AudioFrame.EMPTY)
    final override val frames: StateFlow<AudioFrame?> = _frames.asStateFlow()

    @Volatile private var running: Boolean = false
    private var job: Job? = null

    /** 本帧源独占的分析管线 */
    protected val pipeline = AudioAnalysisPipeline()

    /** 60 Hz 目标节拍（~16.7ms 一帧） */
    protected open val targetFrameIntervalMs: Long = 16L

    /** 子类实现：每帧调用一次，返回原始 PCM float（单声道 [-1,1]） */
    protected abstract fun produceSample(): FloatArray?

    /** 子类实现：启动时一次性初始化（打开 Visualizer / AudioRecord 等） */
    protected open fun onStart() {}

    /** 子类实现：停止时释放资源 */
    protected open fun onStop() {}

    final override val isAvailable: Boolean
        get() = !onIsUnavailable()

    /** 子类返回 true 表示当前数据源不可用（例如 Visualizer 未绑定） */
    protected open fun onIsUnavailable(): Boolean = false

    /**
     * 启动帧循环：
     * 每轮取一帧原始样本 → 分析管线产出一帧 AudioFrame → 写入 StateFlow，
     * 再按目标帧间隔补足剩余时间，使节奏稳定在 ~60Hz。
     */
    @Synchronized
    final override fun start() {
        if (running) return
        running = true
        onStart()

        job = scope.launch {
            while (isActive && running) {
                val t0 = System.currentTimeMillis()
                val sample = produceSample()
                if (sample != null) {
                    val frame = analyze(sample, t0)
                    if (frame != null) _frames.value = frame
                } else {
                    // 不可用时输出 EMPTY，避免视觉端收到 null 直接停画
                    _frames.value = AudioFrame.EMPTY
                }
                val elapsed = System.currentTimeMillis() - t0
                val sleepFor = (targetFrameIntervalMs - elapsed).coerceAtLeast(0L)
                if (sleepFor > 0) delay(sleepFor)
            }
        }
    }

    /** 停止帧循环并释放子类持有的硬件资源（Visualizer / AudioRecord） */
    @Synchronized
    final override fun stop() {
        running = false
        job?.cancel()
        job = null
        onStop()
    }

    /** 子类可 override 使用自定义分析方式；默认走本源独占管线 */
    protected open fun analyze(sample: FloatArray, ts: Long): AudioFrame? {
        pipeline.pushSamples(sample)
        return pipeline.tryProduce(ts)
    }

    /** 当前估算 BPM（数据不足返回 null），供诊断 / 视觉层扩展使用 */
    open fun currentBpm(): Float? = pipeline.currentBpm()
}
