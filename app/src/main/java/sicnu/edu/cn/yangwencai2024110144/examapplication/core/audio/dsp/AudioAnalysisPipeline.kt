package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import kotlin.math.max

/**
 * 统一音频分析管线：原始 PCM 采样 → Hann 窗 → FFT → 64 对数频段 → onset / RMS → AudioFrame。
 *
 * 所有帧源（Visualizer / PCM / Mic / 模拟）最终都喂 [pushSamples]，
 * 管线在独立线程里以固定节拍（~60Hz）产出 StateFlow<AudioFrame?>。
 *
 * 设计要点：
 *   - 管线内部不做新对象分配（除了 AudioFrame 本身是输出）
 *   - 用 [FloatArray] 缓冲复用，稳态零 GC
 *   - 自动 attack/release 平滑，避免频谱跳变导致画布闪烁
 */
class AudioAnalysisPipeline(
    private val fftSize: Int = 1024,
    private val sampleRate: Int = 44_100,
    private val bands: Int = AudioFrame.SPECTRUM_SIZE,
) {
    private val window = HannWindow.get(fftSize)
    private val fftReal = FloatArray(fftSize)
    private val fftImag = FloatArray(fftSize)
    private val magnitude = FloatArray(fftSize / 2 + 1)
    private val spectrumOut = FloatArray(bands)
    private val spectrumSmoothed = FloatArray(bands)
    private val waveformOut = FloatArray(AudioFrame.WAVEFORM_SIZE)
    private val onsetDetector = OnsetDetector(bandCount = bands, sampleRate = sampleRate)
    private val bpmEstimator = BpmEstimator(sampleRate = sampleRate)
    private val spectrumProc = SpectrumProcessor(
        bands = bands,
        sampleRate = sampleRate,
        fftSize = fftSize,
    )

    /** 上一帧 RMS level，用于平滑 */
    private var prevLevel = 0f
    /** attack/release 系数：快速上升、慢速下降 */
    private val attackCoef = 0.6f
    private val releaseCoef = 0.15f

    /**
     * 推入新的 PCM 采样（单声道，[-1, 1]）。内部走环形缓冲，本方法非阻塞。
     * 外部以 hopSize 连续调用即可。
     */
    private val ring = RingBuffer(fftSize * 4)

    fun pushSamples(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        ring.write(samples, offset, length)
    }

    /** 尝试产出一帧 AudioFrame；若缓冲中样本不足则返回 null。 */
    fun tryProduce(timestampMs: Long): AudioFrame? {
        if (ring.available() < fftSize) return null

        // 从环形缓冲 peek FFT_SIZE 个样本
        val raw = FloatArray(fftSize)
        ring.peek(raw, 0, fftSize)
        // 消费 hopSize（避免重复处理完全相同帧导致帧率过高）
        val consumed = FloatArray(fftSize / 2)
        ring.read(consumed)

        // 加窗 + 拷贝到 FFT 输入
        for (i in 0 until fftSize) {
            fftReal[i] = raw[i] * window[i]
            fftImag[i] = 0f
        }

        // 原地 FFT
        Fft.forward(fftReal, fftImag)

        // 幅度谱 + 能量补偿
        val comp = HannWindow.energyCompensation()
        for (i in magnitude.indices) {
            magnitude[i] = kotlin.math.sqrt(
                fftReal[i] * fftReal[i] + fftImag[i] * fftImag[i]
            ) * comp / fftSize
        }

        // 重采样到 bands 个对数频段
        spectrumProc.process(magnitude, spectrumOut)

        // attack/release 平滑
        for (i in 0 until bands) {
            val cur = spectrumOut[i]
            val sm = spectrumSmoothed[i]
            spectrumSmoothed[i] = if (cur > sm) {
                sm + (cur - sm) * attackCoef
            } else {
                sm + (cur - sm) * releaseCoef
            }
        }

        // RMS level（用频谱幅值，近似原始波形能量）
        val level = computeRms(spectrumSmoothed)
        val levelSmoothed = if (level > prevLevel) {
            prevLevel + (level - prevLevel) * attackCoef
        } else {
            prevLevel + (level - prevLevel) * releaseCoef
        }
        prevLevel = levelSmoothed

        // onset 检测
        val beat = onsetDetector.update(spectrumSmoothed, timestampMs)
        if (beat) bpmEstimator.recordOnset(timestampMs)

        // 把原始波形重采样到 WAVEFORM_SIZE 给视觉层（呼吸线画风需要）
        downsampleWaveform(raw, waveformOut)

        return AudioFrame(
            waveform = waveformOut.copyOf(),
            spectrum = spectrumSmoothed.copyOf(),
            level = levelSmoothed,
            beat = beat,
            capturedAtMs = timestampMs,
        )
    }

    private fun computeRms(spectrum: FloatArray): Float {
        var sum = 0.0
        for (v in spectrum) sum += v.toDouble() * v.toDouble()
        return kotlin.math.sqrt(sum / spectrum.size).toFloat()
    }

    /** 把原始 fftSize 点波形降到 WAVEFORM_SIZE 点（峰值采样，保形） */
    private fun downsampleWaveform(src: FloatArray, dst: FloatArray) {
        val blockSize = src.size.toFloat() / dst.size.toFloat()
        for (i in dst.indices) {
            val start = (i * blockSize).toInt()
            val end = ((i + 1) * blockSize).toInt().coerceAtMost(src.size)
            var peak = 0f
            for (j in start until end) {
                val a = kotlin.math.abs(src[j])
                if (a > peak) peak = a
            }
            dst[i] = peak * kotlin.math.sign(src[start].toDouble()).toFloat()
        }
    }

    fun reset() {
        ring.clear()
        spectrumSmoothed.fill(0f)
        prevLevel = 0f
        onsetDetector.reset()
        bpmEstimator.reset()
    }
}
