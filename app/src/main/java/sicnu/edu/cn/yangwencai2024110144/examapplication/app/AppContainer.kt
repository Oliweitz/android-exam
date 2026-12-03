package sicnu.edu.cn.yangwencai2024110144.examapplication.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceArbiter
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceArbiterImpl
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceType
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.FrameSourceManager
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.PlaybackControllerImpl
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.DailyRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.LibraryRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.LibraryRepositoryImpl
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.PresetRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.SettingsRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ShareCodec
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeDailyRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakePresetRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeSettingsRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeShareCodec

/**
 * 手动依赖注入容器。全部惰性装配，Application 启动时只创建对象、不做重活。
 *
 * 当前接线状态：
 *   - 播放 / 音频帧 / 音源仲裁：侍家豪（A）的真实实现（Media3 + Visualizer + AudioRecord）
 *   - 曲库：MediaStore 扫描 + SAF 导入，收藏/歌单持久化
 *   - 画布渲染（B）：core.visual 真实渲染引擎
 *   - 作品/每日/预设/分享码仓储（C）仍为占位实现，替换时只改本文件，页面无需改动
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** 音频帧转发、DSP 等重活走后台线程。 */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * ExoPlayer 只能在创建它的线程访问（Media3 会校验 application thread），
     * 因此播放控制器的进度轮询与 session 读取都必须回到主线程。
     */
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settings: SettingsRepository by lazy { FakeSettingsRepository(appContext) }
    val library: LibraryRepository by lazy { LibraryRepositoryImpl(appContext) }

    /**
     * 播放器把解码后的 PCM 直接喂给播放声场，画布不再依赖 Visualizer/录音权限。
     * `playbackFrames` 是惰性装配的，首次回调时才创建，不会形成初始化环。
     */
    val playback: PlaybackControllerImpl by lazy {
        PlaybackControllerImpl(appContext, mainScope, pcmTap = { samples, length ->
            playbackFrames.pushPcmSamples(samples, 0, length)
        })
    }

    /** 播放声场：PCM 直采 → Visualizer → 合成降级 三级降级 */
    val playbackFrames: FrameSourceManager by lazy {
        FrameSourceManager(appContext, appScope, FrameSourceManager.FrameMode.PLAYBACK)
    }

    /** 麦克风声场 */
    val micFrames: FrameSourceManager by lazy {
        FrameSourceManager(appContext, appScope, FrameSourceManager.FrameMode.MICROPHONE)
    }

    val audioArbiter: AudioSourceArbiter by lazy {
        AudioSourceArbiterImpl(
            onSwitchOut = { type ->
                // 进入麦克风/涂鸦前先暂停播放，避免双源串音与啸叫
                if ((type == AudioSourceType.LIBRARY || type == AudioSourceType.DEMO) &&
                    playback.state.value.isPlaying
                ) {
                    playback.playPause()
                }
            }
        )
    }

    // C 的 Room/真实实现尚未交付：以下四个先保留内存/占位版本，接口保持不变。
    val presets: PresetRepository by lazy { FakePresetRepository() }
    val artworks: ArtworkRepository by lazy { FakeArtworkRepository(appContext) }
    val daily: DailyRepository by lazy { FakeDailyRepository() }
    val shareCodec: ShareCodec by lazy { FakeShareCodec() }

    init {
        // ExoPlayer 的 audioSessionId 在首次 prepare 后才有效，轮询到后绑定给 Visualizer
        appScope.launch {
            while (isActive) {
                // player.audioSessionId 也必须从主线程读取，否则 Media3 会抛线程校验异常。
                val sessionId = withContext(Dispatchers.Main.immediate) {
                    playback.audioSessionId()
                }
                if (sessionId > 0) {
                    playbackFrames.attachAudioSession(sessionId)
                    break
                }
                delay(SESSION_POLL_MS)
            }
        }
    }

    private companion object {
        const val SESSION_POLL_MS = 300L
    }
}
