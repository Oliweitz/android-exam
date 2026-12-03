package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import kotlin.math.abs

/**
 * FrameSnapshot 回归测试：音频层允许任意帧长/帧率，视觉层必须能稳定消化。
 * 重点验证：重采样、节拍冷却、电平升起与静音衰减、null 帧处理。
 */
class FrameSnapshotTest {

    /** 4 点波形 / 2 点频谱也应被重采样到 256 / 64，且满幅输入保持满幅。 */
    @Test
    fun resamplesArbitraryFrameLengths() {
        val snapshot = FrameSnapshot()
        snapshot.submit(frameOfSize(waveSize = 4, spectrumSize = 2, beat = false), nowMs = 1_000L)

        assertEquals(AudioFrame.WAVEFORM_SIZE, snapshot.waveform.size)
        assertEquals(AudioFrame.SPECTRUM_SIZE, snapshot.spectrum.size)
        assertTrue(snapshot.waveform.all { it > 0.99f })
        assertTrue(snapshot.spectrum.all { it > 0.99f })
    }

    /** 100ms 内的连续 beat 只计一次，避免高频脉冲把画面闪花。 */
    @Test
    fun beatSequenceHonoursCooldown() {
        val snapshot = FrameSnapshot()
        snapshot.submit(frameOfSize(4, 2, beat = true), nowMs = 1_000L)
        assertEquals(1L, snapshot.beatSequence)

        snapshot.submit(frameOfSize(4, 2, beat = true), nowMs = 1_050L)
        assertEquals(1L, snapshot.beatSequence)

        snapshot.submit(frameOfSize(4, 2, beat = true), nowMs = 1_200L)
        assertEquals(2L, snapshot.beatSequence)
    }

    /**
     * 有音频时 level 上升、波形保留；超过过期阈值后两者都衰减。
     * 这是“音频停了画面优雅回落而不是瞬间归零”的核心行为。
     */
    @Test
    fun levelRisesWithAudioAndDecaysWhenStale() {
        val snapshot = FrameSnapshot()
        snapshot.submit(frameOfSize(8, 4, level = 0.8f, beat = false), nowMs = 1_000L)

        repeat(10) { step ->
            snapshot.advance(
                dtSec = 1f / 60f,
                nowMs = 1_000L + step * 16L,
                smoothing = 0.4f,
                sensitivity = 0.5f,
                reducedMotion = false
            )
        }
        val hotLevel = snapshot.level
        val hotWave = snapshot.waveform[0]
        assertTrue("level should rise, got $hotLevel", hotLevel > 0.1f)
        assertTrue("waveform should keep signal", hotWave > 0.2f)

        repeat(40) { step ->
            snapshot.advance(
                dtSec = 1f / 60f,
                nowMs = 2_000L + step * 16L,
                smoothing = 0.4f,
                sensitivity = 0.5f,
                reducedMotion = false
            )
        }
        assertTrue("level should decay when stale", snapshot.level < hotLevel)
        assertTrue(
            "waveform should decay when stale",
            abs(snapshot.waveform[0]) < abs(hotWave)
        )
    }

    /** 提交 null 帧应立即把目标电平归零，并在后续帧持续衰减波形。 */
    @Test
    fun nullFrameStartsSilentDecay() {
        val snapshot = FrameSnapshot()
        snapshot.submit(frameOfSize(4, 2, level = 1f, beat = false), nowMs = 1_000L)
        snapshot.submit(null, nowMs = 1_100L)
        repeat(20) {
            snapshot.advance(1f / 60f, 1_100L + it * 16L, 0.3f, 0.5f, false)
        }
        val before = snapshot.waveform[0]
        repeat(40) {
            snapshot.advance(1f / 60f, 2_000L + it * 16L, 0.3f, 0.5f, false)
        }
        assertTrue(abs(snapshot.waveform[0]) < abs(before))
        assertEquals(0f, snapshot.targetLevel, 0f)
    }

    /** 构造任意长度、任意电平的测试帧；内容全 1 便于断言重采样结果。 */
    private fun frameOfSize(
        waveSize: Int,
        spectrumSize: Int,
        level: Float = 1f,
        beat: Boolean
    ) = AudioFrame(
        waveform = FloatArray(waveSize) { 1f },
        spectrum = FloatArray(spectrumSize) { 1f },
        level = level,
        beat = beat,
        capturedAtMs = 0L
    )
}
