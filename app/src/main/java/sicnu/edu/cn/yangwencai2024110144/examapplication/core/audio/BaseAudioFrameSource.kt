package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame

/**
 * 音频帧源公共基类。负责：
 *   - 统一的 StateFlow<AudioFrame?> 输出
 *   - 统一的 start/stop 生命周期
 *   - 产出线程（~60Hz 节拍），子类只需实现 [produceSample] 喂管线
 *   - 自动资源释放
 */
abstract class BaseAudioFrameSource(
    scope: CoroutineScope? = null,
) : AudioFrameSource {

    protected val scope: CoroutineScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _frames = MutableStateFlow<AudioFrame?>(AudioFrame.EMPTY)
    final override val frames: StateFlow<AudioFrame?> = _frames.asStateFlow()

    @Volatile private var running: Boolean = false
    private var job: Job? = null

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
                if (sleepFor > 0) Thread.sleep(sleepFor)
            }
        }
    }

    @Synchronized
    final override fun stop() {
        running = false
        job?.cancel()
        job = null
        onStop()
    }

    /** 子类可 override 使用自己的分析管线；默认走 [DefaultPipelineHolder] */
    protected open fun analyze(sample: FloatArray, ts: Long): AudioFrame? =
        DefaultPipelineHolder.pipeline.let { pipe ->
            pipe.pushSamples(sample)
            pipe.tryProduce(ts)
        }
}

/** 全局复用的分析管线实例（播放路径 / 麦克风路径各自独立） */
internal object DefaultPipelineHolder {
    val pipeline = sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp.AudioAnalysisPipeline()
}
