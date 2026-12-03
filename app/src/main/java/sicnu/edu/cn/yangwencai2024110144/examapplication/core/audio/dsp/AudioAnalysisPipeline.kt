package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 统一音频分析管线：原始 PCM 采样 → Hann 窗 → FFT → 64 对数频段 → onset / RMS → AudioFrame。
 *
 * 所有帧源（Visualizer / PCM / Mic / 模拟）最终都喂 [pushSamples]，
 * 管线由各自帧源的产出循环驱动，以 ~60Hz 产出 AudioFrame。
 *
 * 设计要点：
 *   - 中间缓冲全部复用，稳态不产生临时数组（仅输出 AudioFrame 快照需要两份拷贝）
 *   - 消费步长固定为半个 FFT 窗：只要输入是连续音频，每次调用都能产出一帧，
 *     避免 PCM 分块到达时“快消费→排空→等下一块”的节奏抖动；
 *     环形缓冲满时丢弃最旧数据，延迟有上界，不会无限累积
 *   - attack/release 平滑，避免频谱跳变导致画布闪烁
 *   - level 由原始波形 RMS 计算，与频谱的 dB 压缩解耦，真实反映响度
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

    /** 复用缓冲：取窗前的原始样本 / 已消费的样本 */
    private val raw = FloatArray(fftSize)
    private val consumed = FloatArray(fftSize)

    private val onsetDetector = OnsetDetector(bandCount = bands, sampleRate = sampleRate)
    private val bpmEstimator = BpmEstimator(sampleRate = sampleRate)
    private val spectrumProc = SpectrumProcessor(
        bands = bands,
        sampleRate = sampleRate,
        fftSize = fftSize,
    )

    /** 上一帧 level，用于 attack/release 平滑 */
    private var prevLevel = 0f

    /** attack/release 系数：快速上升、慢速下降 */
    private val attackCoef = 0.6f
    private val releaseCoef = 0.15f

    /** PCM 输入缓冲，容量足够容纳 4 个 FFT 窗 */
    private val ring = RingBuffer(fftSize * 4)

    fun pushSamples(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        if (length > 0) ring.write(samples, offset, length)
    }

    /**
     * 尝试产出一帧 AudioFrame；若缓冲中样本不足则返回 null。
     *
     * 处理顺序：
     * peek 一窗样本 → 加 Hann 窗 → FFT → 幅度谱归一化 → 重采样为 64 对数频段
     * → attack/release 平滑 → 原始波形 RMS 求响度 → onset 检测 → 降采样波形 → 组装 AudioFrame
     */
    fun tryProduce(timestampMs: Long): AudioFrame? {
        val available = ring.available()
        if (available < fftSize) return null

        // peek 一个完整 FFT 窗（不消费）
        ring.peek(raw, 0, fftSize)

        // 固定消费半窗（约 11.6ms @44.1kHz）：
        // 输入通常 ≥ 30.7k samples/s，环形缓冲会一直保持有数据，
        // 因此每个显示帧都能拿到新的波形窗口，视觉上更连续。
        // 若输入更快，write() 会自动丢弃最旧数据，延迟被环形缓冲容量限制在上界。
        val hop = fftSize / 2
        ring.read(consumed, 0, hop)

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
            magnitude[i] = sqrt(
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

        // 响度直接用原始波形 RMS（与频谱 dB 压缩解耦）
        val rawLevel = (computeRms(raw) * LEVEL_GAIN).coerceIn(0f, 1f)
        val levelSmoothed = if (rawLevel > prevLevel) {
            prevLevel + (rawLevel - prevLevel) * attackCoef
        } else {
            prevLevel + (rawLevel - prevLevel) * releaseCoef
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

    /** 当前 BPM 估算（至少需要几次 onset，否则返回 null） */
    fun currentBpm(): Float? = bpmEstimator.estimate()

    private fun computeRms(samples: FloatArray): Float {
        var sum = 0.0
        for (v in samples) sum += v.toDouble() * v.toDouble()
        return sqrt(sum / samples.size).toFloat()
    }

    /** 把原始 fftSize 点波形降到 WAVEFORM_SIZE 点（取块内绝对值最大的样本，保留符号） */
    private fun downsampleWaveform(src: FloatArray, dst: FloatArray) {
        val blockSize = src.size.toFloat() / dst.size.toFloat()
        for (i in dst.indices) {
            val start = (i * blockSize).toInt()
            val end = ((i + 1) * blockSize).toInt().coerceAtMost(src.size)
            var peak = 0f
            for (j in start until end) {
                if (abs(src[j]) > abs(peak)) peak = src[j]
            }
            dst[i] = peak
        }
    }

    fun reset() {
        ring.clear()
        spectrumSmoothed.fill(0f)
        prevLevel = 0f
        onsetDetector.reset()
        bpmEstimator.reset()
    }

    private companion object {
        /** 原始 RMS 一般远小于 1（音乐峰值约 0.2~0.4），乘增益后映射到 0..1 */
        const val LEVEL_GAIN = 3.0f
    }
}
