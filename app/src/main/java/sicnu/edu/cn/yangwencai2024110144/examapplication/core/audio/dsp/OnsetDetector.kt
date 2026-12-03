package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

/**
 * Onset（节拍起音）检测：基于**频谱通量** + 自适应阈值。
 * 用法：每帧调用 [update]，返回 true 表示本帧检测到 onset。
 *
 * 原理：
 *   flux = Σ max(0, mag_cur[i] - mag_prev[i])   （对每个频段的正向增量求和）
 *   threshold = median(flux_history) * α           （自适应）
 *   若 flux > threshold 则 onset=true
 *   加 [minIntervalMs] 防抖：两次 onset 至少间隔这么久。
 */
class OnsetDetector(
    private val bandCount: Int = 64,
    private val sampleRate: Int = 44_100,
    private val frameSize: Int = 1024,
    private val hopSize: Int = 512,
    private val alpha: Float = 1.5f,
    private val minIntervalMs: Long = 80L,
    private val fluxHistorySize: Int = 43,  // ~2 秒 @ 25fps
) {
    private val prevMag = FloatArray(bandCount)
    private val fluxHistory = FloatArray(fluxHistorySize)
    private val scratch = FloatArray(fluxHistorySize)
    private var historyIndex = 0
    private var historyFilled = false
    private var lastOnsetFrameTimeMs = -minIntervalMs

    /**
     * 输入当前帧的频段幅度（bandCount 个，非负），
     * 当前帧的时间戳 [frameTimeMs]（单调递增即可）。
     * 返回本帧是否检测到 onset。
     */
    @Synchronized
    fun update(magnitudes: FloatArray, frameTimeMs: Long): Boolean {
        // 频谱通量：只累计各频段的正向增量，能量突然变强才计入
        var flux = 0f
        for (i in 0 until bandCount) {
            val diff = magnitudes[i] - prevMag[i]
            if (diff > 0f) flux += diff
            prevMag[i] = magnitudes[i]
        }

        // 写入历史窗口（环形），用于自适应阈值
        fluxHistory[historyIndex] = flux
        historyIndex = (historyIndex + 1) % fluxHistorySize
        if (historyIndex == 0) historyFilled = true

        val threshold = adaptiveThreshold()
        val detected = flux > threshold &&
                (frameTimeMs - lastOnsetFrameTimeMs) >= minIntervalMs

        if (detected) lastOnsetFrameTimeMs = frameTimeMs
        return detected
    }

    private fun adaptiveThreshold(): Float {
        val size = if (historyFilled) fluxHistorySize else historyIndex
        if (size <= 1) return Float.MAX_VALUE
        // 复用 scratch 数组排序求中位数，避免每帧分配
        System.arraycopy(fluxHistory, 0, scratch, 0, size)
        java.util.Arrays.sort(scratch, 0, size)
        val median = scratch[size / 2]
        return (median * alpha).coerceAtLeast(1e-4f)
    }

    fun reset() {
        prevMag.fill(0f)
        fluxHistory.fill(0f)
        historyIndex = 0
        historyFilled = false
        lastOnsetFrameTimeMs = -minIntervalMs
    }
}
