package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlin.random.Random

/**
 * 降级模拟波形源：当 Visualizer 和 PCM 路径都不可用时兜底。
 *
 * 产生一个带节拍感的合成波形（正弦 + 低频脉冲 + 随机噪声），
 * 让画布仍有内容可画，不至于黑屏。主要用于：
 *   - 无 RECORD_AUDIO 权限时
 *   - 模拟器 Visualizer 不可用时
 *   - 麦克风权限被拒时
 */
class FallbackFrameSource(
    scope: CoroutineScope? = null,
    private val fftSize: Int = 1024,
) : BaseAudioFrameSource(scope) {

    private val rand = Random(42L)
    private var tick = 0
    private val out = FloatArray(fftSize)

    // 多个叠加正弦，模拟不同乐器频段
    private val freqs = floatArrayOf(55f, 110f, 220f, 440f, 880f)
    private val sampleRate = 44_100f

    override fun onIsUnavailable(): Boolean = false  // 永远可用

    /**
     * 合成一帧波形：
     * 5 个不同频率的正弦叠加模拟乐器频段，每 500ms 加一次低频脉冲模拟节拍，
     * 再叠少量白噪声让画面不呆板。用于无权限 / 模拟器场景的兜底演示。
     */
    override fun produceSample(): FloatArray {
        // 节拍感：每 ~120ms 一次能量脉冲
        val beat = (tick * targetFrameIntervalMs) % 500L < 50L
        val beatBoost = if (beat) 0.8f else 0.0f
        tick++

        for (i in 0 until fftSize) {
            val t = (tick * targetFrameIntervalMs / 1000f) + i / sampleRate
            var v = 0f
            var amp = 1f / freqs.size
            for (f in freqs) {
                v += kotlin.math.sin(2f * kotlin.math.PI.toFloat() * f * t) * amp
            }
            // 低频脉冲 + 少量噪声
            v += beatBoost * kotlin.math.sin(2f * kotlin.math.PI.toFloat() * 2f * t) * 0.3f
            v += rand.nextFloat() * 0.05f - 0.025f
            out[i] = v.coerceIn(-1f, 1f)
        }
        return out
    }
}
