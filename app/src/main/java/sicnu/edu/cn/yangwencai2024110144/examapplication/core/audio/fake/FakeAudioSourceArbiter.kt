package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.fake

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceArbiter
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioSourceType

/** 临时音源仲裁：同一时刻只允许一个占用者。 */
class FakeAudioSourceArbiter : AudioSourceArbiter {

    private val _active = MutableStateFlow<AudioSourceType?>(null)
    override val active: StateFlow<AudioSourceType?> = _active.asStateFlow()

    override fun request(type: AudioSourceType): Boolean {
        val current = _active.value
        return when {
            current == null || current == type -> {
                _active.value = type
                true
            }
            else -> false
        }
    }

    override fun release(type: AudioSourceType) {
        if (_active.value == type) _active.value = null
    }
}
