package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PlaybackState
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RepeatMode
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track
import sicnu.edu.cn.yangwencai2024110144.examapplication.service.PlaybackService

/**
 * PlaybackController 真实现：Media3 ExoPlayer 封装。
 *
 * 职责：
 *   1. 队列 / 播放 / 暂停 / 切歌 / seek / 随机 / 循环
 *   2. 音频焦点 ducking（短暂丢焦点不暂停、duck 音量）+ 永久丢焦点暂停
 *   3. 耳机拔出自动暂停
 *   4. 睡眠定时
 *   5. StateFlow<PlaybackState> 广播，UI / AudioFrameSource 都靠它
 */
@OptIn(markerClass = [UnstableApi::class])
class PlaybackControllerImpl(
    private val appContext: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
) : PlaybackController {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(
            androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus= */ false,  // 自己手动管理，更精细
        )
        .build()

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    // 内部状态
    private var currentQueue: List<Track> = emptyList()
    private var currentIndex: Int = -1
    private var _shuffle: Boolean = false
    private var _repeatMode: RepeatMode = RepeatMode.OFF
    private var isPausedForFocusLoss = false
    private var isDucking = false

    // 音频焦点
    private var focusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (isPausedForFocusLoss) {
                    isPausedForFocusLoss = false
                    // 用户手动恢复由 UI 决定，这里只恢复 duck 状态
                }
                setDucking(false)
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                // 永久丢失：暂停
                if (isPlaying()) {
                    isPausedForFocusLoss = true
                    internalPause()
                }
                setDucking(false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // 短暂丢失：直接暂停
                if (isPlaying()) {
                    isPausedForFocusLoss = true
                    internalPause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // 可 duck：保持播放但降低音量
                setDucking(true)
            }
        }
    }

    // 耳机拔出广播
    private val headsetReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (isPlaying()) {
                    internalPause()
                    // 通知层会提醒用户
                }
            }
        }
    }

    init {
        // 监听播放器事件
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateState(emitPlaying = isPlaying)
            }

            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    androidx.media3.common.Player.STATE_ENDED -> {
                        handleEnded()
                    }
                    androidx.media3.common.Player.STATE_IDLE -> {
                        // 用户主动 stop 或没有 item，由上层控制
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // 切换到新 item 时同步 currentIndex
                val uri = mediaItem?.localConfiguration?.uri?.toString()
                val idx = currentQueue.indexOfFirst { it.uri == uri }
                if (idx >= 0) currentIndex = idx
                updateState()
            }
        })

        // 位置轮询（100ms 一次）
        scope.launch {
            while (isActive) {
                updateState(emitPlaying = _state.value.isPlaying)
                delay(100)
            }
        }

        // 注册耳机拔出
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(headsetReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(headsetReceiver, filter)
        }
    }

    // ---- PlaybackController 接口 ----

    override fun setQueue(tracks: List<Track>, startIndex: Int) {
        require(startIndex in tracks.indices)
        currentQueue = tracks
        currentIndex = startIndex

        val items = tracks.map { track ->
            MediaItem.Builder()
                .setUri(Uri.parse(track.uri))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .apply { track.artworkUri?.let { setArtworkUri(Uri.parse(it)) } }
                        .build()
                )
                .build()
        }
        player.setMediaItems(items, startIndex, 0L)
        player.prepare()
        player.playWhenReady = true
        requestAudioFocus()
        // 拉起后台媒体服务：通知栏 / 锁屏 / 蓝牙按键与前台共用同一个播放器
        PlaybackService.start(appContext)
        updateState()
    }

    override fun playPause() {
        if (player.contentPosition >= 0) {
            if (player.isPlaying) {
                internalPause()
            } else {
                internalPlay()
            }
        } else if (currentQueue.isNotEmpty()) {
            player.play()
            requestAudioFocus()
        }
    }

    override fun next() {
        if (currentQueue.isEmpty()) return
        val next = if (_shuffle) {
            (0 until currentQueue.size).random()
        } else {
            (currentIndex + 1) % currentQueue.size
        }
        player.seekTo(next, 0L)
        player.play()
        requestAudioFocus()
    }

    override fun previous() {
        if (currentQueue.isEmpty()) return
        // 若已播放 > 3 秒，回到本曲开头；否则切上一首
        if (player.contentPosition > 3000L) {
            player.seekTo(0)
        } else {
            val prev = if (_shuffle) {
                (0 until currentQueue.size).random()
            } else {
                (currentIndex - 1 + currentQueue.size) % currentQueue.size
            }
            player.seekTo(prev, 0L)
            player.play()
        }
    }

    override fun seekTo(positionMs: Long) {
        if (player.contentPosition >= 0) {
            player.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    override fun setShuffle(enabled: Boolean) {
        _shuffle = enabled
        player.shuffleModeEnabled = enabled
        updateState()
    }

    override fun setRepeatMode(mode: RepeatMode) {
        _repeatMode = mode
        player.repeatMode = when (mode) {
            RepeatMode.OFF -> androidx.media3.common.Player.REPEAT_MODE_OFF
            RepeatMode.ONE -> androidx.media3.common.Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> androidx.media3.common.Player.REPEAT_MODE_ALL
        }
        updateState()
    }

    // ---- 睡眠定时 ----

    private var sleepJob: Job? = null

    override fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepJob = null
        if (minutes == null) return
        if (minutes <= 0) return

        val delayMs = minutes * 60_000L
        sleepJob = scope.launch {
            delay(delayMs)
            if (isPlaying()) {
                internalPause()
            }
        }
    }

    // ---- 内部 ----

    private fun isPlaying(): Boolean = player.isPlaying

    private fun internalPlay() {
        player.play()
        requestAudioFocus()
        isPausedForFocusLoss = false
    }

    private fun internalPause() {
        player.pause()
        abandonAudioFocusIfNeeded()
    }

    private fun handleEnded() {
        when (_repeatMode) {
            RepeatMode.ONE -> {
                player.seekTo(0)
                player.play()
            }
            RepeatMode.OFF -> {
                if (currentIndex < currentQueue.size - 1) {
                    player.seekToNextMediaItem()
                } else {
                    internalPause()
                }
            }
            RepeatMode.ALL -> {
                player.seekToNextMediaItem()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .setAcceptsDelayedFocusGain(false)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            // API < 26: 旧版 requestAudioFocus
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocusIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            audioManager.abandonAudioFocus(audioFocusListener)
        }
        focusRequest = null
    }

    private fun setDucking(enabled: Boolean) {
        isDucking = enabled
        player.volume = if (enabled) 0.2f else 1.0f
    }

    private fun updateState(emitPlaying: Boolean? = null) {
        val current = currentQueue.getOrNull(currentIndex)
        val playing = emitPlaying ?: player.isPlaying
        _state.value = PlaybackState(
            current = current,
            isPlaying = playing,
            positionMs = player.contentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(0L),
            queue = currentQueue,
            shuffle = _shuffle,
            repeatMode = _repeatMode,
        )
    }

    /** Expose audio session id for VisualizerFrameSource / PCM capture (not part of interface) */
    fun audioSessionId(): Int = player.audioSessionId

    /** 供 PlaybackService 建立 MediaSession / 系统媒体控制（与 App 内播放共用同一个 ExoPlayer） */
    val exoPlayer: ExoPlayer get() = player

    /** 释放所有资源（App 结束时调用） */
    fun release() {
        try {
            appContext.unregisterReceiver(headsetReceiver)
        } catch (_: Throwable) {}
        abandonAudioFocusIfNeeded()
        sleepJob?.cancel()
        player.release()
    }
}
