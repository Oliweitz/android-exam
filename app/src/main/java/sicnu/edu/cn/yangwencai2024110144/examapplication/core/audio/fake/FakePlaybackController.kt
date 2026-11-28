package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.fake

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.PlaybackController
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PlaybackState
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RepeatMode
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/**
 * 临时假播放器：只维护状态与进度，不真正出声。
 * 侍家豪（A）的 Media3 实现替换后，UI 无需改动。
 */
class FakePlaybackController(
    private val scope: CoroutineScope
) : PlaybackController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var ticker: Job? = null
    private var sleepTimer: Job? = null
    private var index = 0

    override fun setQueue(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        index = startIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[index]
        _state.value = PlaybackState(
            current = track,
            isPlaying = true,
            positionMs = 0L,
            durationMs = track.durationMs,
            queue = tracks,
            shuffle = _state.value.shuffle,
            repeatMode = _state.value.repeatMode
        )
        startTicker()
    }

    override fun playPause() {
        if (_state.value.current == null) return
        val playing = !_state.value.isPlaying
        _state.update { it.copy(isPlaying = playing) }
        if (playing) startTicker() else stopTicker()
    }

    override fun next() = moveTo(index + 1)

    override fun previous() {
        if (_state.value.positionMs > 3_000L) {
            seekTo(0L)
        } else {
            moveTo(index - 1)
        }
    }

    override fun seekTo(positionMs: Long) {
        _state.update { it.copy(positionMs = positionMs.coerceIn(0L, it.durationMs)) }
    }

    override fun setShuffle(enabled: Boolean) {
        _state.update { it.copy(shuffle = enabled) }
    }

    override fun setRepeatMode(mode: RepeatMode) {
        _state.update { it.copy(repeatMode = mode) }
    }

    override fun setSleepTimer(minutes: Int?) {
        sleepTimer?.cancel()
        sleepTimer = null
        if (minutes == null) return
        sleepTimer = scope.launch {
            delay(minutes * 60_000L)
            if (_state.value.isPlaying) playPause()
        }
    }

    private fun moveTo(target: Int) {
        val queue = _state.value.queue
        if (queue.isEmpty()) return
        index = when (target) {
            in queue.indices -> target
            else -> if (_state.value.repeatMode == RepeatMode.ALL) 0 else queue.lastIndex
        }
        if (target < 0) index = 0
        val track = queue[index]
        _state.update {
            it.copy(
                current = track,
                positionMs = 0L,
                durationMs = track.durationMs,
                isPlaying = true
            )
        }
        startTicker()
    }

    private fun startTicker() {
        stopTicker()
        ticker = scope.launch {
            while (isActive && _state.value.isPlaying) {
                delay(TICK_MS)
                val current = _state.value
                val nextPosition = current.positionMs + TICK_MS
                if (nextPosition >= current.durationMs) {
                    when (current.repeatMode) {
                        RepeatMode.ONE -> _state.update { it.copy(positionMs = 0L) }
                        else -> moveTo(index + 1)
                    }
                } else {
                    _state.update { it.copy(positionMs = nextPosition) }
                }
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private companion object {
        const val TICK_MS = 500L
    }
}
