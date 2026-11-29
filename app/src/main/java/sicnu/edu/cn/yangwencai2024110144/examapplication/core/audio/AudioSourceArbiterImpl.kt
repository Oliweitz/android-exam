package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceType.DEMO
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceType.LIBRARY
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceType.MIC
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceType.VOICE_SKETCH

/**
 * 音源仲裁状态机：统一管理本地播放 / 演示曲 / 麦克风 / 声音涂鸦，
 * 避免多个音源同时占用音频资源（双源串音、麦克风啸叫、资源泄漏）。
 *
 * 规则（文档 7.1 v2 高级化）：
 *   - 麦克风模式 (MIC) 是独占性最高的：request MIC 时自动 pause LIBRARY/DEMO
 *   - 播放路径 (LIBRARY / DEMO) 互相排斥：切播放源时先淡出旧源再启用新源
 *   - VOICE_SKETCH 和 MIC 类似，但只在录音期间独占
 *   - 仲裁器自身不持有播放器 / 麦克风实例，只发事件——调用方根据事件做事
 *
 * 本类只做**状态机 + 事件广播**，不直接操作播放器。
 */
class AudioSourceArbiterImpl(
    private val onSwitchOut: (AudioSourceType) -> Unit = {},
    private val onSwitchIn: (AudioSourceType) -> Unit = {},
) : AudioSourceArbiter {

    private val _active = MutableStateFlow<AudioSourceType?>(null)
    override val active: StateFlow<AudioSourceType?> = _active.asStateFlow()

    /** 正在请求但还未完全释放的源（处理过渡淡出） */
    private var pending: AudioSourceType? = null

    @Synchronized
    override fun request(type: AudioSourceType): Boolean {
        val cur = _active.value
        if (cur == type) return true

        // 麦克风 / 涂鸦：独占，必须先把播放路径 pause
        if (type == MIC || type == VOICE_SKETCH) {
            if (cur == LIBRARY || cur == DEMO) {
                onSwitchOut(cur)
            }
            // 若已经有别的独占源，拒绝
            if (cur == MIC || cur == VOICE_SKETCH) return false
        }

        // 播放路径之间切换
        if ((type == LIBRARY || type == DEMO) && (cur == LIBRARY || cur == DEMO)) {
            onSwitchOut(cur!!)
        }

        // 已有独占源（MIC / VOICE_SKETCH）时，不允许切到播放源——先释放独占源
        if ((type == LIBRARY || type == DEMO) && (cur == MIC || cur == VOICE_SKETCH)) {
            return false
        }

        // 都没问题，切换
        if (cur != null) onSwitchOut(cur)
        _active.value = type
        pending = null
        onSwitchIn(type)
        return true
    }

    @Synchronized
    override fun release(type: AudioSourceType) {
        if (_active.value == type) {
            _active.value = null
            onSwitchOut(type)
        }
    }

    /** 强制释放所有（退出 App 时调用） */
    @Synchronized
    fun releaseAll() {
        val cur = _active.value ?: return
        _active.value = null
        onSwitchOut(cur)
    }
}
