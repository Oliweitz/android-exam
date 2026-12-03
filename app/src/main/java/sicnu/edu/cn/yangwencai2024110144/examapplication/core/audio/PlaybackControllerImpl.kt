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
    /**
     * 解码后的 PCM 回调（单声道 float）。用于驱动实时声场；
     * 回调线程是播放器的音频线程，接收方只做拷贝入队，不能阻塞。
     */
    private val pcmTap: ((FloatArray, Int) -> Unit)? = null,
) : PlaybackController {

    /** 系统音频服务，用于申请/放弃音频焦点 */
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /**
     * 全 App 唯一的 ExoPlayer 实例：
     * 前台 UI、Service 的 MediaSession、Visualizer 都围绕它工作。
     * handleAudioFocus=false 表示焦点由本类手动管理，以便实现 ducking 等细分策略。
     * 传入 [pcmTap] 时在音频链路里挂 Tee，把 PCM 复制给声场分析。
     */
    private val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .apply {
            pcmTap?.let { tap ->
                setRenderersFactory(PcmTapRenderersFactory(appContext, tap))
            }
        }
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

    // ---- 内部状态 ----
    /** 当前播放队列（与 ExoPlayer 的 mediaItem 列表保持一一对应） */
    private var currentQueue: List<Track> = emptyList()

    /** 当前曲目在队列中的下标，-1 表示尚未开始播放 */
    private var currentIndex: Int = -1

    /** 随机播放开关，与 player.shuffleModeEnabled 保持同步 */
    private var _shuffle: Boolean = false

    /** 循环模式，与 player.repeatMode 保持同步 */
    private var _repeatMode: RepeatMode = RepeatMode.OFF

    /** 是否因丢失音频焦点被系统暂停（用于恢复时判断要不要自动续播） */
    private var isPausedForFocusLoss = false

    /** 是否处于 ducking 状态（来电铃响等场景，只降音量不暂停） */
    private var isDucking = false

    // 音频焦点
    private var focusRequest: AudioFocusRequest? = null
    /**
     * 音频焦点回调，按系统给的四种事件分别处理：
     * GAIN 恢复、LOSS 永久丢失（暂停）、LOSS_TRANSIENT 短暂丢失（暂停）、
     * LOSS_TRANSIENT_CAN_DUCK 允许压低音量（ducking）。
     */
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

    // 耳机拔出广播：系统发出 ACTION_AUDIO_BECOMING_NOISY 时自动暂停，避免外放尴尬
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
        // 监听播放器事件：播放状态、播放结束、切歌，统一汇总到 StateFlow
        player.addListener(object : androidx.media3.common.Player.Listener {
            /** 播放/暂停状态变化时立即刷新 UI 状态 */
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateState(emitPlaying = isPlaying)
            }

            /** 一曲播完时按循环模式决定下一首还是暂停 */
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

            /** 切歌时用 URI 反查队列下标，保证 currentIndex 与播放器一致 */
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // 切换到新 item 时同步 currentIndex
                val uri = mediaItem?.localConfiguration?.uri?.toString()
                val idx = currentQueue.indexOfFirst { it.uri == uri }
                if (idx >= 0) currentIndex = idx
                updateState()
            }
        })

        // 进度轮询：ExoPlayer 没有"播放位置变化"的回调，只能定时拉取。
        // 100ms 一次兼顾进度条流畅度与主线程开销（Media3 要求在主线程访问 player）。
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

    // ---- PlaybackController 接口实现 ----

    /**
     * 设置播放队列并从 [startIndex] 开始播放。
     * 会把每个 Track 转成 MediaItem，并把标题/艺人/封面写入媒体元数据，
     * 这样通知栏、锁屏和蓝牙设备都能显示歌曲信息。
     */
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

    /** 播放/暂停切换：已在播放则暂停并释放焦点，否则恢复播放并重新申请焦点 */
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

    /** 下一首：随机模式下随机取一首，否则顺序取下一首（到队尾回到第一首） */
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

    /**
     * 上一首：
     * 已播放超过 3 秒时，先回到本曲开头（主流播放器惯例）；
     * 否则才切到真正的上一首。
     */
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

    /** 跳转到指定毫秒位置，负数自动夹到 0 */
    override fun seekTo(positionMs: Long) {
        if (player.contentPosition >= 0) {
            player.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    /** 开关随机播放（同步给 ExoPlayer，保证系统媒体控制也生效） */
    override fun setShuffle(enabled: Boolean) {
        _shuffle = enabled
        player.shuffleModeEnabled = enabled
        updateState()
    }

    /** 设置循环模式（关闭 / 单曲循环 / 列表循环） */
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

    /**
     * 睡眠定时：到点自动暂停。
     * 传 null 或 <=0 表示取消定时；重复调用会先取消上一个定时器。
     */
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

    /**
     * 一曲自然播放结束后的处理：
     * - 单曲循环：回到开头继续播
     * - 关闭循环：队列还有下一首就播，否则暂停
     * - 列表循环：交给 ExoPlayer 的 repeatMode 自动处理
     */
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

    /**
     * 申请音频焦点（API 26+ 用 AudioFocusRequest，低版本走旧接口）。
     * 拿到焦点才真正有权播放，避免与其他 App 抢声音。
     */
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

    /** ducking：被短暂抢占焦点时把音量降到 20%，恢复后还原 */
    private fun setDucking(enabled: Boolean) {
        isDucking = enabled
        player.volume = if (enabled) 0.2f else 1.0f
    }

    /**
     * 把播放器内部状态汇总成可观察的快照，广播给 UI / 迷你播放器 / 帧源。
     * [emitPlaying] 为空时以播放器实时状态为准。
     */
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

    /** 暴露 audioSessionId 给 VisualizerFrameSource 绑定声场分析（不属于接口契约） */
    fun audioSessionId(): Int = player.audioSessionId

    /** 供 PlaybackService 建立 MediaSession / 系统媒体控制（与 App 内播放共用同一个 ExoPlayer） */
    val exoPlayer: ExoPlayer get() = player

    /** 释放资源：注销广播、放弃焦点、取消定时器、释放播放器（App 退出时调用） */
    fun release() {
        try {
            appContext.unregisterReceiver(headsetReceiver)
        } catch (_: Throwable) {}
        abandonAudioFocusIfNeeded()
        sleepJob?.cancel()
        player.release()
    }
}
