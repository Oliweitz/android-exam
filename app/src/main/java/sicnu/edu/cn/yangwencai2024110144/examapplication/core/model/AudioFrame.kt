package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/**
 * 一帧音频快照。约定：帧发布后不再修改数组内容；
 * 视觉端必须兼容任意长度与任意帧率。
 */
class AudioFrame(
    val waveform: FloatArray,
    val spectrum: FloatArray,
    val level: Float,
    val beat: Boolean,
    val capturedAtMs: Long
) {
    companion object {
        const val WAVEFORM_SIZE = 256
        const val SPECTRUM_SIZE = 64

        val EMPTY = AudioFrame(
            waveform = FloatArray(WAVEFORM_SIZE),
            spectrum = FloatArray(SPECTRUM_SIZE),
            level = 0f,
            beat = false,
            capturedAtMs = 0L
        )
    }
}
