package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/** 播放模式：关闭 / 单曲循环 / 列表循环。 */
enum class RepeatMode { OFF, ONE, ALL }

/**
 * 播放状态的唯一快照：声场、乐库、迷你播放器都只订阅这一份 StateFlow，
 * 避免各页面各自维护播放状态导致不同步。
 */
data class PlaybackState(
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val queue: List<Track> = emptyList(),
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF
)
