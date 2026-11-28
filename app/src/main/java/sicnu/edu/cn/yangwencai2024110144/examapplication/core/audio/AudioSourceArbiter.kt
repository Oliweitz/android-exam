package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.flow.StateFlow

enum class AudioSourceType { LIBRARY, DEMO, MIC, VOICE_SKETCH }

/**
 * 音源仲裁：统一管理播放 / 演示曲 / 麦克风 / 涂鸦，避免同时占用音频资源。
 * 实现由侍家豪（A）提供。
 */
interface AudioSourceArbiter {
    val active: StateFlow<AudioSourceType?>
    fun request(type: AudioSourceType): Boolean
    fun release(type: AudioSourceType)
}
