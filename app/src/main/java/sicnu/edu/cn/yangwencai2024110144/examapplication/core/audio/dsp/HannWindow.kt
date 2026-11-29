package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hann 窗 / Hanning 窗：W[n] = 0.5 * (1 - cos(2πn/(N-1)))
 * 用于 FFT 前的窗函数，减少频谱泄漏。
 */
object HannWindow {

    /** 缓存：相同 N 复用 */
    private val cache = HashMap<Int, FloatArray>()

    fun get(n: Int): FloatArray = cache.getOrPut(n) {
        FloatArray(n).also { w ->
            val denom = (n - 1).toFloat()
            for (i in 0 until n) {
                w[i] = 0.5f * (1f - cos(2f * PI.toFloat() * i / denom))
            }
        }
    }

    /** 对 [input] 原地乘 Hann 窗 */
    fun applyInPlace(input: FloatArray) {
        val w = get(input.size)
        for (i in input.indices) {
            input[i] *= w[i]
        }
    }

    /**
     * 能量补偿系数。Hann 窗 coherent gain ≈ 0.5，
     * FFT 幅度谱乘 1/gain ≈ 2.0 恢复实际幅度。
     */
    fun energyCompensation(): Float = 2.0f

    /** 占位：避免 unused import 警告 */
    @Suppress("unused")
    private val _keep = arrayOf(PI, cos(0.0), sin(0.0))
}
