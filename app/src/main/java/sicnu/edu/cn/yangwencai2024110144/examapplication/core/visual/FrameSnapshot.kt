package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame

/**
 * 渲染端持有的音频帧快照（纯 Kotlin，可单测）。
 *
 * 视觉契约允许任意长度/任意帧率的帧；这里用固定缓冲区做重采样，
 * 稳定态下不产生新数组。电平用与帧率无关的 attack/release 平滑，
 * 音频停止后画面优雅衰减而不是瞬间归零。
 *
 * 数据流：AudioFrame(来自音频层) → [submit] 重采样/记录 → [advance] 平滑/衰减
 * → 渲染器每帧读取 waveform/spectrum/level/beatSequence。
 *
 * 设计要点：
 * - waveform 保留正负号（[-1,1]），spectrum 只保留非负能量；
 * - level 不直接使用原始值，而是以 [targetLevel] 为目标做指数趋近；
 * - 新帧先写入 target 缓冲，显示缓冲在 advance() 里平滑逼近：
 *   音频帧是离散到达的（尤其 PCM 分块），直接整帧替换会让线条“一顿一顿”，
 *   12–60ms 的时间平滑能把整帧跳变抹成连续形变；
 * - 超过 [STALE_MS] 没收到新帧视为“音频已停”，目标清零并优雅衰减。
 */
class FrameSnapshot {

    /** 固定 256 点波形，渲染器无需关心输入帧长度。 */
    val waveform = FloatArray(AudioFrame.WAVEFORM_SIZE)

    /** 固定 64 个对数频段能量。 */
    val spectrum = FloatArray(AudioFrame.SPECTRUM_SIZE)

    /** 新帧的目标波形；显示用 [waveform] 逐帧逼近它，避免离散跳变。 */
    private val targetWaveform = FloatArray(AudioFrame.WAVEFORM_SIZE)

    /** 新帧的目标频谱；显示用 [spectrum] 逐帧逼近它。 */
    private val targetSpectrum = FloatArray(AudioFrame.SPECTRUM_SIZE)

    /** 是否已经收到过第一帧；首帧直接对齐，避免线条从 0 慢慢长出来。 */
    private var hasSignal = false

    /** 平滑后的响度 0..1，渲染器的振幅/亮度主要靠它。 */
    var level: Float = 0f
        private set

    /** 最近一帧的原始目标响度，供诊断/调试读取。 */
    var targetLevel: Float = 0f
        private set

    /** 已检测到的节拍序号；渲染器通过“序号是否变化”触发一次性脉冲，避免重复。 */
    var beatSequence: Long = 0L
        private set

    /** 帧来自音频层的时间戳，仅用于诊断。 */
    var capturedAtMs: Long = 0L
        private set

    private var lastSubmitMs = 0L
    private var lastBeatMs = Long.MIN_VALUE / 2
    private var silent = true

    /**
     * 提交一帧音频。
     *
     * [frame] 为 null 表示音源停止，会让 [advance] 走静音衰减路径。
     * 非 null 时：重采样波形/频谱、更新目标电平、按冷却时间累计节拍序号。
     *
     * @param nowMs 接收时刻（SystemClock.elapsedRealtime），用于判断帧是否过期
     */
    fun submit(frame: AudioFrame?, nowMs: Long) {
        lastSubmitMs = nowMs
        if (frame == null) {
            silent = true
            targetLevel = 0f
            targetWaveform.fill(0f)
            targetSpectrum.fill(0f)
            return
        }
        silent = false
        // 新帧先进入目标缓冲；显示缓冲由 advance() 平滑逼近。
        resample(frame.waveform, targetWaveform, signed = true)
        resample(frame.spectrum, targetSpectrum, signed = false)
        if (!hasSignal) {
            // 首帧直接对齐：既保留单测的“submit 后立即可读”语义，
            // 也避免第一次出声时线条从零缓慢长出来。
            targetWaveform.copyInto(waveform)
            targetSpectrum.copyInto(spectrum)
            hasSignal = true
        }
        targetLevel = if (frame.level.isFinite()) frame.level.coerceIn(0f, 1f) else 0f
        capturedAtMs = frame.capturedAtMs
        // 节拍冷却：100ms 内的连续 beat 只算一次，避免高频脉冲把画面闪花。
        if (frame.beat && nowMs - lastBeatMs >= BEAT_COOLDOWN_MS) {
            lastBeatMs = nowMs
            beatSequence++
        }
    }

    /**
     * 每帧推进一次平滑/衰减。
     *
     * @param smoothing 0..1；越大 attack/release 时间常数越长，画面越“黏”
     * @param sensitivity 0..1；对目标电平做增益
     * @param reducedMotion 减少动效时不做视觉衰减下限归零等“动效增强”
     */
    fun advance(
        dtSec: Float,
        nowMs: Long,
        smoothing: Float,
        sensitivity: Float,
        reducedMotion: Boolean
    ) {
        // 没在收帧，或超过 220ms 没收到新帧 → 视为静音。
        val stale = silent || nowMs - lastSubmitMs > STALE_MS
        val gain = 0.5f + sensitivity.coerceIn(0f, 1f) * 1.3f
        val target = if (stale) 0f else (targetLevel * gain).coerceIn(0f, 1f)

        val s = smoothing.coerceIn(0f, 1f)
        // 上升（attack）比下降（release）快，符合“声音起得快、落得慢”的听感。
        val tau = if (target > level) {
            RenderMath.lerp(0.03f, 0.35f, s)
        } else {
            RenderMath.lerp(0.12f, 0.85f, s)
        }
        level = RenderMath.approach(level, target, tau, dtSec)
        // 很小的残余电平直接归零，避免线条在静音时抖动。
        if (!reducedMotion && level < 0.0015f) level = 0f

        if (stale) {
            // 音频已停：目标清零，下面的平滑会让波形/频谱优雅地衰减到静止态。
            targetWaveform.fill(0f)
            targetSpectrum.fill(0f)
        }

        // 时间维度平滑：把离散到达的窗口过渡成连续形变。
        // 平滑参数越大，过渡越缓（线条越“黏”，但更稳）。
        val dt = dtSec.coerceIn(0f, 0.05f)
        val waveTau = if (stale) STALE_DECAY_SEC else RenderMath.lerp(0.012f, 0.040f, s)
        val spectrumTau =
            if (stale) STALE_DECAY_SEC else RenderMath.lerp(0.020f, 0.060f, s)
        for (i in waveform.indices) {
            waveform[i] = RenderMath.approach(waveform[i], targetWaveform[i], waveTau, dt)
        }
        for (i in spectrum.indices) {
            spectrum[i] = RenderMath.approach(spectrum[i], targetSpectrum[i], spectrumTau, dt)
        }
    }

    /** 清空到初始静音状态；画风重置/页面销毁时调用。 */
    fun reset() {
        waveform.fill(0f)
        spectrum.fill(0f)
        targetWaveform.fill(0f)
        targetSpectrum.fill(0f)
        hasSignal = false
        level = 0f
        targetLevel = 0f
        beatSequence = 0L
        capturedAtMs = 0L
        lastSubmitMs = 0L
        lastBeatMs = Long.MIN_VALUE / 2
        silent = true
    }

    /**
     * 把任意长度的输入重采样到固定输出长度。
     *
     * - 长度相同：逐点拷贝；
     * - 长度不同：线性插值，保证视觉上连续、不出现断层；
     * - [signed] 决定是否保留负值：波形需要，频谱不需要。
     */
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

    /** 过滤 NaN/无穷大并夹取范围：波形 [-1,1]，频谱 [0,1]。 */
    private fun sanitize(value: Float, signed: Boolean): Float {
        if (!value.isFinite()) return 0f
        return if (signed) value.coerceIn(-1f, 1f) else value.coerceIn(0f, 1f)
    }

    private companion object {
        /** 超过这个时间没有新帧，就当作音频已停。 */
        const val STALE_MS = 220L

        /** 静音后波形/频谱的指数衰减时间常数（秒）。 */
        const val STALE_DECAY_SEC = 0.45f

        /** 两次有效节拍的最小间隔，防止画面被高频脉冲闪花。 */
        const val BEAT_COOLDOWN_MS = 100L
    }
}
