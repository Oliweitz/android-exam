package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp.AudioAnalysisPipeline

/**
 * PCM 直采路径：通过 Media3 AudioProcessor / TeeAudioProcessor 挂到播放管线中，
 * 抽取原始 PCM 采样，喂给音频分析管线。
 *
 * 为什么要这样做？
 *   - Visualizer 路径需要 RECORD_AUDIO 权限（系统限制）
 *   - PCM 直采直接从播放器拿数据，**不需要额外录音权限**
 *   - 但实现更复杂，需要修改 ExoPlayer 管线
 *
 * 本类提供：
 *   1. [pushSamples] —— 让 Media3 AudioProcessor 回调喂数据进来
 *   2. 内部独立的分析管线（与播放声场共享同一个 Pipeline 池）
 *   3. StateFlow<AudioFrame?> 输出
 *
 * [isAvailable] 只有当外部真的开始 pushSamples 后才返回 true。
 *
 * 集成方式（李怀钦 / PlaybackService 处）：
 * ```kotlin
 * val teeProcessor = object : AudioProcessor() {
 *     override fun queueInput(input: ByteBuffer) {
 *         // 把 input 里的 PCM byte 转 float 后喂 pcmSource.pushSamples(...)
 *     }
 * }
 * player.addAudioProcessor(teeProcessor)
 * ```
 */
class PcmCaptureSource(
    scope: CoroutineScope? = null,
    private val fftSize: Int = 1024,
    private val sampleRate: Int = 44_100,
) : BaseAudioFrameSource(scope) {

    private val pipe = AudioAnalysisPipeline(fftSize, sampleRate)

    /** 是否真的有数据喂进来过——以此判断 availability */
    @Volatile private var hasData: Boolean = false

    private var checkJob: kotlinx.coroutines.Job? = null

    override fun onIsUnavailable(): Boolean = !hasData

    /** 由 Media3 AudioProcessor 调用，喂入原始 PCM float（单声道 [-1, 1]） */
    fun pushSamples(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        pipe.pushSamples(samples, offset, length)
        hasData = true
    }

    override fun produceSample(): FloatArray? {
        // PCM 路径的数据是被动喂进来的，produceSample 直接返回 null，
        // 但基类的帧循环仍会调用 analyze()，而 analyze 会从 pipe.tryProduce 拿缓存
        return null
    }

    /** 覆盖基类 analyze：直接从 pipe tryProduce 拿结果（pipe 自己有缓冲） */
    override fun analyze(sample: FloatArray, ts: Long) = pipe.tryProduce(ts)
}
