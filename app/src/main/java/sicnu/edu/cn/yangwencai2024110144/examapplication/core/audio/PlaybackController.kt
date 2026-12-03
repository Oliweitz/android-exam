package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.flow.StateFlow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PlaybackState
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RepeatMode
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/**
 * 播放控制契约（第 1 周冻结的共享接口，签名变更需团队同意）。
 * 实现由侍家豪（A）在 [PlaybackControllerImpl] 中基于 Media3 ExoPlayer 提供。
 *
 * 设计原则：
 *   - 所有操作都通过 [state] 单向广播结果，调用方不直接持有播放器；
 *   - 焦点、耳机拔出、睡眠定时等系统行为由实现内部处理，调用方无感知。
 */
interface PlaybackController {

    /** 当前播放状态快照（当前曲目、进度、队列、随机/循环等），UI 只观察不修改 */
    val state: StateFlow<PlaybackState>

    /**
     * 设置播放队列并从 [startIndex] 开始播放。
     * [startIndex] 必须落在 [tracks] 下标范围内，否则抛出 IllegalArgumentException。
     */
    fun setQueue(tracks: List<Track>, startIndex: Int)

    /** 播放 / 暂停切换 */
    fun playPause()

    /** 下一首 */
    fun next()

    /** 上一首（已播放超过 3 秒时先回到本曲开头） */
    fun previous()

    /** 跳转到指定毫秒位置，负数按 0 处理 */
    fun seekTo(positionMs: Long)

    /** 开关随机播放 */
    fun setShuffle(enabled: Boolean)

    /** 设置循环模式：关闭 / 单曲循环 / 列表循环 */
    fun setRepeatMode(mode: RepeatMode)

    /** 睡眠定时：分钟数；传 null 或 <=0 表示取消定时 */
    fun setSleepTimer(minutes: Int?)
}
