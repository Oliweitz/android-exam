package sicnu.edu.cn.yangwencai2024110144.examapplication.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioFrameSource
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceArbiter
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.PlaybackController
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.fake.FakeAudioSource
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.fake.FakeAudioSourceArbiter
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.fake.FakePlaybackController
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.DailyRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.LibraryRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.PresetRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.SettingsRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ShareCodec
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeDailyRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeLibraryRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakePresetRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeSettingsRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake.FakeShareCodec

/**
 * 手动依赖注入容器。全部惰性装配，Application 启动时只创建对象、不做重活。
 *
 * 当前除设置与文件写入外，音频与仓储均为临时假实现：
 * A 侍家豪替换 playback / *Frames / audioArbiter；
 * B 杨文才提供 VisualizerView 后，声场页只替换画布；
 * C 罗政替换 presets / artworks / library / daily / shareCodec。
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings: SettingsRepository by lazy { FakeSettingsRepository(appContext) }
    val library: LibraryRepository by lazy { FakeLibraryRepository() }
    val playback: PlaybackController by lazy { FakePlaybackController(appScope) }
    val playbackFrames: AudioFrameSource by lazy { FakeAudioSource(appScope, mic = false) }
    val micFrames: AudioFrameSource by lazy { FakeAudioSource(appScope, mic = true) }
    val audioArbiter: AudioSourceArbiter by lazy { FakeAudioSourceArbiter() }
    val presets: PresetRepository by lazy { FakePresetRepository() }
    val artworks: ArtworkRepository by lazy { FakeArtworkRepository(appContext) }
    val daily: DailyRepository by lazy { FakeDailyRepository() }
    val shareCodec: ShareCodec by lazy { FakeShareCodec() }
}
