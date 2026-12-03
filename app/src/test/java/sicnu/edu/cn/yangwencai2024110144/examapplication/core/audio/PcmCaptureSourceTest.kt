package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * PCM 直采回归测试：确认 push 进来的真实采样能穿过分析管线，
 * 产出非静音帧（画布靠它律动），并确认首帧回调只触发一次。
 */
class PcmCaptureSourceTest {

    @Test
    fun pushedPcmProducesNonSilentFrames() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val source = PcmCaptureSource(scope)
        try {
            source.start()

            // 440Hz 正弦，幅度 0.5，44.1kHz 单声道
            val samples = FloatArray(4_096) { i ->
                (0.5 * sin(2.0 * PI * 440.0 * i / 44_100.0)).toFloat()
            }
            source.pushSamples(samples)

            val frame = withTimeout(3_000) {
                source.frames.first { f ->
                    f != null && f.level > 0.1f && f.waveform.any { abs(it) > 0.05f }
                }
            }
            assertNotNull(frame)
        } finally {
            source.stop()
            scope.cancel()
        }
    }

    @Test
    fun firstDataCallbackFiresOnlyOnce() = runBlocking {
        var calls = 0
        val source = PcmCaptureSource(onFirstData = { calls++ })
        source.pushSamples(FloatArray(16) { 0.1f })
        source.pushSamples(FloatArray(16) { 0.2f })
        assertEquals(1, calls)
    }
}
