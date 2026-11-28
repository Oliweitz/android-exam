package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.flow.StateFlow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame

/**
 * 音频帧源（播放声场 / 麦克风）。实现由侍家豪（A）在 core/audio 提供。
 */
interface AudioFrameSource {
    val frames: StateFlow<AudioFrame?>
    val isAvailable: Boolean
    fun start()
    fun stop()
}
