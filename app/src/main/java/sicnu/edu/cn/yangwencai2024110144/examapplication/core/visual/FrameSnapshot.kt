package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import kotlin.math.exp

/**
 * 渲染端持有的音频帧快照（纯 Kotlin，可单测）。
 *
 * 视觉契约允许任意长度/任意帧率的帧；这里用固定缓冲区做重采样，
 * 稳定态下不产生新数组。电平用与帧率无关的 attack/release 平滑，
 * 音频停止后画面优雅衰减而不是瞬间归零。
 */
class FrameSnapshot {

    val waveform = FloatArray(AudioFrame.WAVEFORM_SIZE)
    val spectrum = FloatArray(AudioFrame.SPECTRUM_SIZE)

    var level: Float = 0f
        private set

    var targetLevel: Float = 0f
        private set

    var beatSequence: Long = 0L
        private set

    var capturedAtMs: Long = 0L
        private set

    private var lastSubmitMs = 0L
    private var lastBeatMs = Long.MIN_VALUE / 2
    private var silent = true

    fun submit(frame: AudioFrame?, nowMs: Long) {
        lastSubmitMs = nowMs
        if (frame == null) {
            silent = true
            targetLevel = 0f
            return
        }
        silent = false
        resample(frame.waveform, waveform, signed = true)
        resample(frame.spectrum, spectrum, signed = false)
        targetLevel = if (frame.level.isFinite()) frame.level.coerceIn(0f, 1f) else 0f
        capturedAtMs = frame.capturedAtMs
        if (frame.beat && nowMs - lastBeatMs >= BEAT_COOLDOWN_MS) {
            lastBeatMs = nowMs
            beatSequence++
        }
    }

    fun advance(
        dtSec: Float,
        nowMs: Long,
        smoothing: Float,
        sensitivity: Float,
        reducedMotion: Boolean
    ) {
        val stale = silent || nowMs - lastSubmitMs > STALE_MS
        val gain = 0.5f + sensitivity.coerceIn(0f, 1f) * 1.3f
        val target = if (stale) 0f else (targetLevel * gain).coerceIn(0f, 1f)
        val s = smoothing.coerceIn(0f, 1f)
        val tau = if (target > level) {
            RenderMath.lerp(0.03f, 0.35f, s)
        } else {
            RenderMath.lerp(0.12f, 0.85f, s)
        }
        level = RenderMath.approach(level, target, tau, dtSec)
        if (!reducedMotion && level < 0.0015f) level = 0f

        if (stale) {
            val decay = exp(-dtSec.coerceIn(0f, 0.1f) / STALE_DECAY_SEC)
            for (i in waveform.indices) waveform[i] *= decay
            for (i in spectrum.indices) spectrum[i] *= decay
        }
    }

    fun reset() {
        waveform.fill(0f)
        spectrum.fill(0f)
        level = 0f
        targetLevel = 0f
        beatSequence = 0L
        capturedAtMs = 0L
        lastSubmitMs = 0L
        lastBeatMs = Long.MIN_VALUE / 2
        silent = true
    }

    private fun resample(input: FloatArray, output: FloatArray, signed: Boolean) {
        if (input.isEmpty()) {
            output.fill(0f)
            return
        }
        if (input.size == output.size) {
            for (i in output.indices) {
                output[i] = sanitize(input[i], signed)
            }
            return
        }
        val step = (input.size - 1).toFloat() / (output.size - 1).coerceAtLeast(1)
        for (i in output.indices) {
            val pos = i * step
            val left = pos.toInt().coerceIn(0, input.lastIndex)
            val right = (left + 1).coerceAtMost(input.lastIndex)
            val frac = pos - left
            val a = sanitize(input[left], signed)
            val b = sanitize(input[right], signed)
            output[i] = sanitize(a + (b - a) * frac, signed)
        }
    }

    private fun sanitize(value: Float, signed: Boolean): Float {
        if (!value.isFinite()) return 0f
        return if (signed) value.coerceIn(-1f, 1f) else value.coerceIn(0f, 1f)
    }

    private companion object {
        const val STALE_MS = 220L
        const val STALE_DECAY_SEC = 0.45f
        const val BEAT_COOLDOWN_MS = 100L
    }
}
