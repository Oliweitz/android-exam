package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.CoroutineScope

/**
 * PCM 直采路径：通过 Media3 AudioProcessor / TeeAudioProcessor 挂到播放管线中，
 * 抽取原始 PCM 采样，喂给音频分析管线。
 *
 * 为什么要这样做？
 *   - Visualizer 路径需要 RECORD_AUDIO 权限（系统限制）
 *   - PCM 直采直接从播放器拿数据，**不需要额外录音权限**
 *   - 但实现更复杂，需要修改 ExoPlayer 管线
 *
 * [isAvailable] 只有当外部真的开始 pushSamples 后才返回 true。
 *
 * 集成方式（在 PlaybackControllerImpl 里挂 AudioProcessor）：
 * ```kotlin
 * val teeProcessor = object : BaseAudioProcessor() {
 *     override fun queueInput(inputBuffer: ByteBuffer) {
 *         // 把 inputBuffer 里的 PCM 转 float 后喂 pcmSource.pushSamples(...)
 *     }
 * }
 * ```
 */
class PcmCaptureSource(
    scope: CoroutineScope? = null,
    /** 首次收到 PCM 数据时回调，让 FrameSourceManager 立即把活跃源切到 PCM。 */
    private val onFirstData: (() -> Unit)? = null,
) : BaseAudioFrameSource(scope) {

    /** 是否真的有数据喂进来过——以此判断 availability */
    @Volatile private var hasData: Boolean = false

    override fun onIsUnavailable(): Boolean = !hasData

    /** 由 Media3 AudioProcessor 调用，喂入原始 PCM float（单声道 [-1, 1]） */
    fun pushSamples(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        if (length <= 0) return
        pipeline.pushSamples(samples, offset, length)
        if (!hasData) {
            hasData = true
            onFirstData?.invoke()
        }
    }

    /**
     * PCM 路径的数据是被动喂进来的，这里返回空样本让基类照常进入 analyze，
     * analyze 从本源管线里取已经缓冲好的数据产出帧。
     * 空数组是常量，不会每帧分配。
     */
    override fun produceSample(): FloatArray = EMPTY_SAMPLES

    private companion object {
        val EMPTY_SAMPLES = FloatArray(0)
    }
}
