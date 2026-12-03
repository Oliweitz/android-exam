package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

import kotlin.math.roundToInt

/**
 * BPM 估算：收集 [maxOnsets] 个 onset 时间戳，
 * 用直方图法找最常见的间隔（中位数），换算成 BPM。
 *
 * 不追求高精度——只用来给视觉层提供"节拍频率"这个粗指标。
 */
class BpmEstimator(
    private val maxOnsets: Int = 50,
    private val hopSize: Int = 512,
    private val sampleRate: Int = 44_100,
) {
    /** onset 时间戳数组，环形写入 */
    private val onsetTimesMs = LongArray(maxOnsets)
    private var index = 0
    private var count = 0

    @Synchronized
    fun recordOnset(frameTimeMs: Long) {
        onsetTimesMs[index] = frameTimeMs
        index = (index + 1) % maxOnsets
        if (count < maxOnsets) count++
    }

    /**
     * 估算 BPM。数据不足（< 3 个 onset）返回 null。
     * 算法：取所有 onset 之间的差值，用中位数代替均值，抵抗 outliers。
     */
    @Synchronized
    fun estimate(): Float? {
        if (count < 3) return null

        // 环形缓冲满时按写入顺序还原成时间序列，否则直接取前 count 个
        val times = if (count == maxOnsets) {
            // 环形已满，按写入顺序排列
            val sorted = LongArray(maxOnsets)
            for (i in 0 until maxOnsets) {
                sorted[i] = onsetTimesMs[(index + i) % maxOnsets]
            }
            sorted
        } else {
            onsetTimesMs.copyOf(count)
        }

        val intervals = FloatArray(times.size - 1)
        for (i in intervals.indices) {
            intervals[i] = (times[i + 1] - times[i]).toFloat()
        }

        // 只保留 80ms ~ 1500ms 范围内的间隔（对应 40 ~ 750 BPM）
        val filtered = intervals.filter { it in 80f..1500f }
        if (filtered.size < 3) return null

        val median = filtered.sorted()[filtered.size / 2]
        val bpm = 60_000f / median
        // 合理音乐范围：60 ~ 200 BPM
        return bpm.coerceIn(60f, 200f)
    }

    fun reset() {
        onsetTimesMs.fill(0L)
        index = 0
        count = 0
    }
}
