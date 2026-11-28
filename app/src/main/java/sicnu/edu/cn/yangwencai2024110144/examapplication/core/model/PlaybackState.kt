package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

enum class RepeatMode { OFF, ONE, ALL }

data class PlaybackState(
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val queue: List<Track> = emptyList(),
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF
)
