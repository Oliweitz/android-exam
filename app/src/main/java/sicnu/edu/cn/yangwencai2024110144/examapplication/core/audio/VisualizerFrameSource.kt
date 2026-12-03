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
    @Volatile private var sessionId: Int = 0

    /** Visualizer 输出 8-bit 无符号波形，128 表示静音 */
    private val waveBuffer = ByteArray(captureSize)
    private val floatBuffer = FloatArray(captureSize)

    @SuppressLint("MissingPermission")
    fun attach(audioSessionId: Int) {
        sessionId = audioSessionId
        // 已启动则重启以重新绑定
        visualizer?.let {
            runCatching { it.release() }
            visualizer = null
        }
        try {
            val v = Visualizer(sessionId)
            v.captureSize = captureSize
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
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

    override fun produceSample(): FloatArray? {
        val v = visualizer ?: return null
        return try {
            // getWaveForm 返回 8-bit 无符号波形，128 为静音
            val r = v.getWaveForm(waveBuffer)
            if (r <= 0) return null
            for (i in 0 until r) {
                floatBuffer[i] = ((waveBuffer[i].toInt() and 0xFF) - 128) / 128f
            }
            floatBuffer.copyOf(r)
        } catch (_: Throwable) {
            null
        }
    }

    override fun onStop() {
        visualizer?.let { runCatching { it.release() } }
        visualizer = null
    }
}
