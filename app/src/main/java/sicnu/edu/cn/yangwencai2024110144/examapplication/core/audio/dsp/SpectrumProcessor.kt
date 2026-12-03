package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * 频谱重采样：把 FFT 输出的线性频率 bin，
 * 映射到 N 个**对数频段**（模拟人耳对频率的感知），
 * 并做 RMS 归一化，输出 [0, 1] 范围。
 */
class SpectrumProcessor(
    /** 目标频段数量，默认 64，与 AudioFrame.SPECTRUM_SIZE 对齐 */
    private val bands: Int = 64,
    /** 采样率 */
    private val sampleRate: Int = 44_100,
    /** FFT 点数 */
    private val fftSize: Int = 1024,
    /** 频段下限 Hz */
    private val minFreq: Float = 20f,
    /** 频段上限 Hz（实际可能被 Nyquist 截断） */
    private val maxFreq: Float = 8_000f,
) {
    private val nyquist = sampleRate / 2f

    /** 每个目标频段对应的 FFT bin 范围 [lo, hi)，预计算后缓存 */
    private val bandRanges: Array<Pair<Int, Int>>

    init {
        val maxSafeFreq = maxFreq.coerceAtMost(nyquist * 0.9f)
        val minBin = (minFreq / nyquist * fftSize).toInt().coerceAtLeast(1)
        val maxBin = (maxSafeFreq / nyquist * fftSize).toInt().coerceAtMost(fftSize / 2)

        bandRanges = Array(bands) { i ->
            val t = i.toFloat() / bands
            // 对数映射：第 i 个频段的上下边界频率按等比数列分布，
            // 这样低频（人耳敏感）分得更细，高频分得粗，接近听觉特性
            val loFreq = minFreq * (maxSafeFreq / minFreq).pow(t)
            val hiFreq = minFreq * (maxSafeFreq / minFreq).pow(t + 1f / bands)
            val lo = (loFreq / nyquist * fftSize).toInt().coerceIn(minBin, maxBin)
            val hi = (hiFreq / nyquist * fftSize).toInt().coerceIn(lo + 1, maxBin + 1)
            lo to hi
        }
    }

    /**
     * 输入 [magnitude] 为 FFT 幅度谱（长度 fftSize/2+1），
     * 输出 [bands] 个频段值，[0, 1]，做 RMS + 归一化。
     */
    fun process(magnitude: FloatArray, output: FloatArray) {
        for (i in 0 until bands) {
            val (lo, hi) = bandRanges[i]
            var sum = 0.0
            for (j in lo until hi) {
                val m = magnitude[j]
                sum += (m.toDouble() * m.toDouble())
            }
            val rms = sqrt(sum / (hi - lo).coerceAtLeast(1))
            output[i] = rms.toFloat()
        }

        // 按峰值归一化，但设下限：安静段的小噪声不会被放大成满幅
        var peak = 0f
        for (i in 0 until bands) {
            if (output[i] > peak) peak = output[i]
        }
        val divisor = max(peak, MIN_PEAK)
        for (i in 0 until bands) {
            val normalized = (output[i] / divisor).coerceIn(0f, 1f)
            // 幅度 dB 压缩：-40dB..0dB 映射到 0..1
            val db = 20f * log10(normalized + 1e-5f)
            output[i] = ((db + DB_FLOOR) / DB_FLOOR).coerceIn(0f, 1f)
        }
    }

    /** 计算单帧 RMS level，返回 [0, 1] */
    fun rmsLevel(magnitude: FloatArray): Float {
        var sum = 0.0
        // 用前 N/2 个 bin（跳过直流）
        val n = magnitude.size.coerceAtMost(fftSize / 2 + 1)
        for (i in 1 until n) {
            sum += magnitude[i].toDouble() * magnitude[i].toDouble()
        }
        val rms = sqrt(sum / (n - 1).coerceAtLeast(1))
        // 粗略归一化（FFT 幅度 ≈ 原始 * N/2，除以 N/2 转回 [0,1]）
        return (rms * 2f / fftSize).toFloat().coerceIn(0f, 1f)
    }

    private companion object {
        /** 峰值下限：低于该值视为静音，避免把小噪声放大到满幅 */
        const val MIN_PEAK = 0.02f

        /** dB 动态范围下限（映射到 0），即 -40dB 以下视为 0 */
        const val DB_FLOOR = 40f
    }
}
