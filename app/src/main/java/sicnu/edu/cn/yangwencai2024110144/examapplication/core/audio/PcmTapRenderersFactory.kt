package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 在 ExoPlayer 解码后的 PCM 链路上挂一个 Tee：音频照常送去播放，
 * 同时复制一份单声道 float 采样给声场分析管线。
 *
 * 相比 `Visualizer`，这条路不依赖 RECORD_AUDIO 权限，也不受设备/模拟器
 * 对 Visualizer 的限制，因此在任何设备上都能跟着真实音乐律动。
 */
@OptIn(UnstableApi::class)
class PcmTapRenderersFactory(
    context: Context,
    private val onSamples: (FloatArray, Int) -> Unit,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink {
        val tee = TeeAudioProcessor(MonoPcmSink(onSamples))
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf<AudioProcessor>(tee))
            .build()
    }
}

/**
 * 把解码器输出的多声道 PCM 下混成单声道 float（[-1, 1]）。
 *
 * 注意：回调里的数组会被复用，接收方必须在回调内拷贝/写入自己的缓冲，
 * 不能长期持有。
 */
@OptIn(UnstableApi::class)
internal class MonoPcmSink(
    private val onSamples: (FloatArray, Int) -> Unit,
) : TeeAudioProcessor.AudioBufferSink {

    private var channelCount: Int = 2
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private var mono: FloatArray = FloatArray(0)

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        this.channelCount = channelCount.coerceAtLeast(1)
        this.encoding = encoding
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        val bytesPerSample = bytesPerSample(encoding) ?: return
        val frameSize = bytesPerSample * channelCount
        val frameCount = buffer.remaining() / frameSize
        if (frameCount <= 0) return
        if (mono.size < frameCount) mono = FloatArray(frameCount)

        // duplicate 不消费原缓冲；字节序按输入格式选择（Android 解码器通常为小端）。
        val view = buffer.duplicate().order(bufferOrder(encoding))
        var outIndex = 0
        while (view.remaining() >= frameSize) {
            var sum = 0f
            for (ch in 0 until channelCount) {
                sum += readSample(view, encoding)
            }
            mono[outIndex++] = (sum / channelCount).coerceIn(-1f, 1f)
        }
        if (outIndex > 0) onSamples(mono, outIndex)
    }

    private fun bytesPerSample(encoding: Int): Int? = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN,
        C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_FLOAT_BIG_ENDIAN -> 4
        else -> null
    }

    private fun bufferOrder(encoding: Int): ByteOrder = when (encoding) {
        C.ENCODING_PCM_16BIT_BIG_ENDIAN,
        C.ENCODING_PCM_24BIT_BIG_ENDIAN,
        C.ENCODING_PCM_32BIT_BIG_ENDIAN,
        C.ENCODING_PCM_FLOAT_BIG_ENDIAN -> ByteOrder.BIG_ENDIAN
        else -> ByteOrder.nativeOrder()
    }

    private fun readSample(buffer: ByteBuffer, encoding: Int): Float = when (encoding) {
        C.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xFF) - 128) / 128f
        C.ENCODING_PCM_16BIT,
        C.ENCODING_PCM_16BIT_BIG_ENDIAN -> buffer.getShort() / 32768f
        C.ENCODING_PCM_24BIT -> {
            val b0 = buffer.get().toInt() and 0xFF
            val b1 = buffer.get().toInt() and 0xFF
            val b2 = buffer.get().toInt() // 符号扩展到高 8 位，正好补齐 24-bit 负数
            ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
        }
        C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
            val b2 = buffer.get().toInt()
            val b1 = buffer.get().toInt() and 0xFF
            val b0 = buffer.get().toInt() and 0xFF
            ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
        }
        C.ENCODING_PCM_32BIT,
        C.ENCODING_PCM_32BIT_BIG_ENDIAN -> buffer.getInt() / 2147483648f
        C.ENCODING_PCM_FLOAT,
        C.ENCODING_PCM_FLOAT_BIG_ENDIAN -> buffer.getFloat()
        else -> 0f
    }
}
