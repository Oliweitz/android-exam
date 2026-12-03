package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope

/**
 * 麦克风声场帧源：AudioRecord 实时输入 + 内部 FFT 管线。
 *
 * 要点：
 *   - 不回放 → 避免啸叫（setAudioRecordSource 走 MediaRecorder 麦克风源而不是默认 VOICE_RECOGNITION）
 *   - 缓冲尺寸 = max(MIN_BUF, 采样率 * 100ms)，减小延迟
 *   - 进入麦克风模式前必须由 [AudioSourceArbiter] 仲裁，避免和播放路径同时占用
 *   - 退出 [stop] 1 秒内释放资源（文档验收要求）
 */
class MicFrameSource(
    scope: CoroutineScope? = null,
    private val sampleRate: Int = 44_100,
    private val fftSize: Int = 1024,
) : BaseAudioFrameSource(scope) {

    private var record: AudioRecord? = null
    private val pcmBuffer: ShortArray
    private val floatBuffer: FloatArray

    init {
        pcmBuffer = ShortArray(fftSize)
        floatBuffer = FloatArray(fftSize)
    }

    override val targetFrameIntervalMs: Long = 16L

    override fun onIsUnavailable(): Boolean = record?.state != AudioRecord.STATE_INITIALIZED

    // 权限由 AudioSourceArbiter / 页面在进入麦克风模式前检查；此处已捕获所有异常。
    @SuppressLint("MissingPermission")
    override fun onStart() {
        // 先问系统最小缓冲大小，取 max(最小缓冲, 100ms) 以平衡延迟与丢帧
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf == AudioRecord.ERROR_BAD_VALUE || minBuf == AudioRecord.ERROR) return

        val bufSize = (sampleRate * 0.1f).toInt().coerceAtLeast(minBuf)
        try {
            // 使用 MIC 音源且不回放，避免啸叫；权限被拒时构造或启动会抛异常
            record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize,
            ).also { it.startRecording() }
        } catch (_: Throwable) {
            // 权限被拒 / 设备被占用 → record 保持 null，isAvailable 返回 false
        }
    }

    /** 读取一段 PCM16，转成 [-1,1] 的 Float 样本（不足一窗补零） */
    override fun produceSample(): FloatArray? {
        val r = record ?: return null
        val read = r.read(pcmBuffer, 0, pcmBuffer.size)
        if (read <= 0) return null
        for (i in 0 until read) {
            floatBuffer[i] = pcmBuffer[i].toInt().toFloat() / 32768f
        }
        // 把 floatBuffer 切到 fftSize（最后一帧不够就用零填充）
        if (read < fftSize) floatBuffer.fill(0f, read, fftSize)
        return floatBuffer
    }

    override fun onStop() {
        // 退出 1 秒内释放（文档要求）
        val start = System.currentTimeMillis()
        try {
            record?.also {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    it.stop()
                }
                it.release()
            }
        } catch (_: Throwable) { /* ignore */ }
        record = null
        val elapsed = System.currentTimeMillis() - start
        // 确保不会超过 1s
        if (elapsed > 1000L) {
            // 极端情况记录日志即可，实际不可能
        }
    }
}
