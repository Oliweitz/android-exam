package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.fake

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.AudioFrameSource
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * 临时假音频源：无 Media3/Visualizer 时也能开发声场页。
 * 侍家豪（A）实现真源后可整体替换，接口保持不变。
 */
class FakeAudioSource(
    private val scope: CoroutineScope,
    private val mic: Boolean = false
) : AudioFrameSource {

    private val _frames = MutableStateFlow<AudioFrame?>(null)
    override val frames: StateFlow<AudioFrame?> = _frames.asStateFlow()
    override val isAvailable: Boolean = true

    private var job: Job? = null
    private var phase = 0f

    override fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                _frames.value = nextFrame()
                delay(FRAME_INTERVAL_MS)
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
        _frames.value = null
    }

    private fun nextFrame(): AudioFrame {
        phase += 0.06f
        val base = if (mic) 0.32f else 0.52f
        val swell = 0.30f * sin(phase * 1.7f).toFloat()
        val level = (base + swell).coerceIn(0f, 1f)
        val freq = if (mic) 3f else 2f
        val waveform = FloatArray(AudioFrame.WAVEFORM_SIZE) { i ->
            val x = i / AudioFrame.WAVEFORM_SIZE.toFloat()
            val envelope = sin(PI * x).toFloat()
            val noise = (sin(phase * 5.3f + i * 0.37f) * 0.12f)
            ((sin(2f * PI.toFloat() * freq * x + phase) + noise) * envelope * level)
                .coerceIn(-1f, 1f)
        }
        val spectrum = FloatArray(AudioFrame.SPECTRUM_SIZE) { i ->
            val falloff = 1f / (1f + i * 0.12f)
            val wobble = 0.5f + 0.5f * sin(phase * 2.1f + i * 0.42f).toFloat()
            (falloff * wobble * (0.35f + level * 0.65f)).coerceIn(0f, 1f)
        }
        val beat = abs(sin(phase * 0.9f)) > 0.985f
        return AudioFrame(
            waveform = waveform,
            spectrum = spectrum,
            level = level,
            beat = beat,
            capturedAtMs = SystemClock.elapsedRealtime()
        )
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 33L
    }
}
