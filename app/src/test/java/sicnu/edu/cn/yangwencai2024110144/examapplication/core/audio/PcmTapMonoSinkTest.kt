package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** PCM Tee 的下混逻辑：多声道 → 单声道、各采样格式 → [-1, 1] float。 */
@OptIn(UnstableApi::class)
class PcmTapMonoSinkTest {

    @Test
    fun stereoSixteenBitIsDownmixed() {
        val received = mutableListOf<Float>()
        val sink = MonoPcmSink { samples, length ->
            for (i in 0 until length) received += samples[i]
        }
        sink.flush(44_100, 2, C.ENCODING_PCM_16BIT)

        val buffer = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder())
        // 第一帧：左右反相 → 下混为 0
        buffer.putShort(16_384).putShort((-16_384).toShort())
        // 第二帧：左右满幅 → 约 1.0
        buffer.putShort(32_767).putShort(32_767)
        buffer.flip()
        sink.handleBuffer(buffer)

        assertEquals(2, received.size)
        assertEquals(0f, received[0], 1e-4f)
        assertEquals(32_767 / 32_768f, received[1], 1e-4f)
    }

    @Test
    fun floatMonoPassesThroughUnchanged() {
        val received = mutableListOf<Float>()
        val sink = MonoPcmSink { samples, length ->
            for (i in 0 until length) received += samples[i]
        }
        sink.flush(48_000, 1, C.ENCODING_PCM_FLOAT)

        val buffer = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder())
        buffer.putFloat(0.25f)
        buffer.putFloat(-0.5f)
        buffer.flip()
        sink.handleBuffer(buffer)

        assertEquals(listOf(0.25f, -0.5f), received)
    }

    @Test
    fun unsupportedEncodingProducesNoSamples() {
        var called = false
        val sink = MonoPcmSink { _, _ -> called = true }
        sink.flush(44_100, 2, C.ENCODING_INVALID)
        sink.handleBuffer(ByteBuffer.allocate(8))

        assertEquals(false, called)
    }
}
