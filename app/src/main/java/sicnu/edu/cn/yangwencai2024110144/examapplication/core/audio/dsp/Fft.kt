package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * radix-2 基-2 快速傅里叶变换（原地、非递归）。
 * 输入长度必须是 2 的幂。结果写入 [real]/[imag]，长度保持 N。
 *
 * 本实现专为音频分析设计：输入为实数波形，N 点 FFT 后只取前 N/2+1 个复数。
 */
object Fft {

    /** 执行 radix-2 FFT（正向，未归一化）。 */
    fun forward(real: FloatArray, imag: FloatArray) {
        val n = real.size
        require(n > 0 && (n and (n - 1)) == 0) { "FFT size must be power of two, got $n" }
        require(imag.size == n)

        // 位反转重排：把输入按二进制下标倒序排列，为后续蝶形运算做准备
        var j = 0
        for (i in 1 until n) {
            var bit = n ushr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit ushr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        // 蝶形运算：len 从 2 倍增到 n，每级用旋转因子合并左右两半
        var len = 2
        while (len <= n) {
            val half = len ushr 1
            val angle = -2.0 * PI / len
            val wReal0 = cos(angle).toFloat()
            val wImag0 = sin(angle).toFloat()

            for (i in 0 until n step len) {
                var wReal = 1f
                var wImag = 0f
                for (k in 0 until half) {
                    val ur = real[i + k]
                    val ui = imag[i + k]
                    val vr = real[i + k + half] * wReal - imag[i + k + half] * wImag
                    val vi = real[i + k + half] * wImag + imag[i + k + half] * wReal

                    real[i + k] = ur + vr
                    imag[i + k] = ui + vi
                    real[i + k + half] = ur - vr
                    imag[i + k + half] = ui - vi

                    val nwr = wReal * wReal0 - wImag * wImag0
                    wImag = wReal * wImag0 + wImag * wReal0
                    wReal = nwr
                }
            }
            len = len shl 1
        }
    }

    /**
     * 实数 FFT 便捷方法：输入 [waveform]（长度 N，2 的幂），
     * 输出 [magnitude] 长度 N/2+1，值为幅度（未归一化）。
     */
    fun magnitude(waveform: FloatArray, magnitude: FloatArray) {
        val n = waveform.size
        require(magnitude.size >= n / 2 + 1)

        val real = FloatArray(n)
        val imag = FloatArray(n)
        System.arraycopy(waveform, 0, real, 0, n)

        forward(real, imag)

        for (i in 0..n / 2) {
            magnitude[i] = kotlin.math.sqrt(real[i] * real[i] + imag[i] * imag[i])
        }
    }

    /** 下一个 2 的幂（≥ n）。 */
    fun nextPow2(n: Int): Int {
        var p = 1
        while (p < n) p = p shl 1
        return p
    }
}
