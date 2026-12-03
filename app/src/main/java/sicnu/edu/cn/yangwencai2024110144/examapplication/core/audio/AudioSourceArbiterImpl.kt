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

    /**
     * 请求切换到某个音源，返回是否成功。
     *
     * 判定顺序：
     * 1. 已是目标源 → 直接成功；
     * 2. 独占源（麦克风 / 涂鸦）之间互斥 → 拒绝；
     * 3. 独占源占用期间请求播放源 → 拒绝（必须先 release）；
     * 4. 其余情况：先停旧源（onSwitchOut），再启用新源（onSwitchIn）。
     */
    @Synchronized
    override fun request(type: AudioSourceType): Boolean {
        val cur = _active.value
        if (cur == type) return true

        val curExclusive = cur == MIC || cur == VOICE_SKETCH
        val typeExclusive = type == MIC || type == VOICE_SKETCH

        // 两个独占源不能同时存在（麦克风 vs 声音涂鸦）
        if (curExclusive && typeExclusive) return false
        // 独占源占用期间，播放请求被拒绝——必须先 release
        if (curExclusive && !typeExclusive) return false

        // 统一在这里停旧源，保证 onSwitchOut 每次切换只回调一次
        if (cur != null) onSwitchOut(cur)

        _active.value = type
        onSwitchIn(type)
        return true
    }

    /** 释放指定音源：只有它当前处于活跃状态时才真正清空 */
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
