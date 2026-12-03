package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.annotation.SuppressLint
import android.media.audiofx.Visualizer
import kotlinx.coroutines.CoroutineScope

/**
 * Visualizer 路径：依赖 Android 的 Visualizer + 播放器 audio session。
 * 优点：实现简单，不需要 RECORD_AUDIO 权限以外的特殊处理；
 * 缺点：部分设备上被系统限制或模拟器上不可用。
 *
 * 使用前必须先调用 [attach] 传入播放器 audio session id，否则不可用。
 */
class VisualizerFrameSource(
    scope: CoroutineScope? = null,
    private val captureSize: Int = 1024,
) : BaseAudioFrameSource(scope) {

    @Volatile private var visualizer: Visualizer? = null
    @Volatile private var sessionId: Int = 0

    private val pcmBuffer = ByteArray(captureSize)

    @SuppressLint("MissingPermission")
    fun attach(audioSessionId: Int) {
        sessionId = audioSessionId
        // 已启动则重启以重新绑定
        if (visualizer != null) {
            visualizer?.release()
            visualizer = null
        }
        try {
            val v = Visualizer(sessionId)
            v.captureSize = captureSize
            v.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
            v.enabled = true
            if (v.enabled) {
                visualizer = v
            } else {
                v.release()
            }
        } catch (_: Throwable) {
            // 设备不支持、缺少录音权限或 session 不可用 → 标记为 unavailable
        }
    }

    override fun onIsUnavailable(): Boolean = visualizer == null

    override fun produceSample(): FloatArray? {
        val v = visualizer ?: return null
        return try {
            // 必须先获取波形；频谱用 getFft 但我们自己做 FFT 以统一管线
            val r = v.getWaveForm(pcmBuffer)
            if (r < 0) return null
            byteToFloat(pcmBuffer, r)
        } catch (_: Throwable) {
            null
        }
    }

    override fun onStop() {
        visualizer?.release()
        visualizer = null
    }

    /** byte → float（16bit PCM → [-1, 1]），单声道 */
    private fun byteToFloat(data: ByteArray, len: Int): FloatArray {
        val floatLen = len / 2
        val out = FloatArray(floatLen)
        for (i in 0 until floatLen) {
            val b0 = data[i * 2].toInt()
            val b1 = data[i * 2 + 1].toInt()
            val sample = (b1 shl 8) or (b0 and 0xFF)
            out[i] = sample.toShort().toInt().toFloat() / 32768f
        }
        return out
    }
}
