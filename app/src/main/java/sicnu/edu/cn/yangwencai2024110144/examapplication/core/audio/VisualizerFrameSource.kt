package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.annotation.SuppressLint
import android.media.audiofx.Visualizer
import kotlinx.coroutines.CoroutineScope

/**
 * Visualizer 路径：依赖 Android 的 Visualizer + 播放器 audio session。
 * 优点：实现简单，不需要额外的音频管线改造；
 * 缺点：需要 RECORD_AUDIO 权限，部分设备/模拟器上被系统限制。
 *
 * 使用前必须先调用 [attach] 传入播放器 audio session id，否则不可用。
 */
class VisualizerFrameSource(
    scope: CoroutineScope? = null,
    private val captureSize: Int = 1024,
) : BaseAudioFrameSource(scope) {

    @Volatile private var visualizer: Visualizer? = null

    /** Visualizer 输出 8-bit 无符号波形，128 表示静音 */
    private val waveBuffer = ByteArray(captureSize)
    private val floatBuffer = FloatArray(captureSize)

    /**
     * 绑定播放器的音频会话。
     * [audioSessionId] 来自 ExoPlayer.audioSessionId，必须在播放器 prepare 之后才有效；
     * 绑定失败（无录音权限 / 设备不支持 / 模拟器）时保持 unavailable，由上层降级。
     */
    @SuppressLint("MissingPermission")
    fun attach(audioSessionId: Int) {
        // 已绑定则先释放，重新绑定新的会话
        visualizer?.let {
            runCatching { it.release() }
            visualizer = null
        }
        try {
            val v = Visualizer(audioSessionId)
            v.captureSize = captureSize          // 单次采集的采样点数
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED  // 归一化，避免不同设备音量差异
            v.enabled = true
            if (v.enabled) {
                visualizer = v
            } else {
                runCatching { v.release() }
            }
        } catch (_: Throwable) {
            // 设备不支持 / 无录音权限 / session 不可用 → 标记为 unavailable
        }
    }

    override fun onIsUnavailable(): Boolean = visualizer == null

    /**
     * 取一帧波形。
     * getWaveForm 返回 8-bit 无符号 PCM：0~255，128 表示静音，
     * 这里换算成 [-1, 1] 的浮点样本再交给分析管线。
     */
    override fun produceSample(): FloatArray? {
        val v = visualizer ?: return null
        return try {
            // getWaveForm 返回 8-bit 无符号波形，128 为静音
            val r = v.getWaveForm(waveBuffer)
            if (r <= 0) return null
            for (i in 0 until r) {
                floatBuffer[i] = ((waveBuffer[i].toInt() and 0xFF) - 128) / 128f
            }
            // 不足一窗时补零，复用同一个数组避免每帧分配
            if (r < captureSize) floatBuffer.fill(0f, r, captureSize)
            floatBuffer
        } catch (_: Throwable) {
            null
        }
    }

    override fun onStop() {
        visualizer?.let { runCatching { it.release() } }
        visualizer = null
    }
}
