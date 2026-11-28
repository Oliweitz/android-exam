package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.flow.StateFlow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PlaybackState
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RepeatMode
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/**
 * 播放控制契约。实现由侍家豪（A）基于 Media3 提供。
 */
interface PlaybackController {
    val state: StateFlow<PlaybackState>
    fun setQueue(tracks: List<Track>, startIndex: Int)
    fun playPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun setShuffle(enabled: Boolean)
    fun setRepeatMode(mode: RepeatMode)
    fun setSleepTimer(minutes: Int?)
}
