package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.dsp

import kotlin.math.min

/**
 * 无锁环形缓冲（单生产者 / 单消费者模型）。
 * 音频采集线程写，分析线程读，避免 alloc 与 synchronized 开销。
 *
 * @param capacity 缓冲总容量，必须是 2 的幂（便于 & (mask) 取模）。
 */
class RingBuffer(capacity: Int) {

    private val buf: FloatArray
    private val mask: Int

    @Volatile private var writePos: Long = 0L
    @Volatile private var readPos: Long = 0L

    init {
        require(capacity > 0 && (capacity and (capacity - 1)) == 0) {
            "capacity must be a power of two, got $capacity"
        }
        buf = FloatArray(capacity)
        mask = capacity - 1
    }

    /** 当前可读元素数量 */
    fun available(): Int = (writePos - readPos).toInt().coerceAtLeast(0)

    /** 空闲槽位数量 */
    fun free(): Int = buf.size - available()

    /** 写入一段采样。若空间不足则丢弃最旧数据覆盖（不会阻塞）。 */
    @Synchronized
    fun write(src: FloatArray, offset: Int = 0, length: Int = src.size - offset) {
        var w = writePos
        val capacity = buf.size
        // 若空间不足，推进 readPos 丢弃旧数据
        val need = length
        val drop = (need - (capacity - (w - readPos).toInt())).coerceAtLeast(0)
        if (drop > 0) {
            readPos += drop
        }
        for (i in 0 until length) {
            // 用 & mask 代替 % 取模：容量是 2 的幂，位运算更快
            buf[((w + i) and mask.toLong()).toInt()] = src[offset + i]
        }
        writePos += length
    }

    /** 读取最多 [dst.size] 个采样到 [dst]，返回实际读取数量。 */
    @Synchronized
    fun read(dst: FloatArray, offset: Int = 0, length: Int = dst.size - offset): Int {
        val avail = available()
        val n = min(length, avail)
        var r = readPos
        for (i in 0 until n) {
            dst[offset + i] = buf[((r + i) and mask.toLong()).toInt()]
        }
        readPos += n
        return n
    }

    /** 直接 peek 不消费，把数据读到 [dst] */
    @Synchronized
    fun peek(dst: FloatArray, offset: Int = 0, length: Int = dst.size - offset): Int {
        val avail = available()
        val n = min(length, avail)
        var r = readPos
        for (i in 0 until n) {
            dst[offset + i] = buf[((r + i) and mask.toLong()).toInt()]
        }
        return n
    }

    fun clear() {
        writePos = 0L
        readPos = 0L
    }
}
