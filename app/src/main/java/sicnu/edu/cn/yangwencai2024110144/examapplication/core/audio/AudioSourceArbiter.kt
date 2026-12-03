package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.flow.StateFlow

/**
 * 音源类型：
 *   LIBRARY       本地音乐播放
 *   DEMO          内置演示曲
 *   MIC           麦克风实时输入（独占）
 *   VOICE_SKETCH  声音涂鸦录音（独占，P1）
 */
enum class AudioSourceType { LIBRARY, DEMO, MIC, VOICE_SKETCH }

/**
 * 音源仲裁契约（第 1 周冻结的共享接口，签名变更需团队同意）。
 * 实现由侍家豪（A）在 [AudioSourceArbiterImpl] 中提供。
 *
 * 目的：统一管理播放 / 演示曲 / 麦克风 / 涂鸦，避免同时占用音频资源
 * 导致的双源串音、麦克风啸叫与资源泄漏。
 */
interface AudioSourceArbiter {

    /** 当前占用的音源；null 表示没有音源在用 */
    val active: StateFlow<AudioSourceType?>

    /**
     * 请求切换到 [type]。
     * @return true 表示切换成功；false 表示被独占源占用等原因拒绝。
     */
    fun request(type: AudioSourceType): Boolean

    /** 释放指定音源；只有它当前处于活跃状态时才会真正清空 */
    fun release(type: AudioSourceType)
}
