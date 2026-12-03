package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderMathTest {

    @Test
    fun easingStartsAtZeroAndEndsAtOne() {
        assertEquals(0f, RenderMath.easeInOutCubic(0f), 1e-6f)
        assertEquals(1f, RenderMath.easeInOutCubic(1f), 1e-6f)
        assertEquals(0f, RenderMath.smoothStep(0f), 1e-6f)
        assertEquals(1f, RenderMath.smoothStep(1f), 1e-6f)
    }

    @Test
    fun easingIsMonotonic() {
        var previous = -1f
        for (step in 0..40) {
            val value = RenderMath.easeInOutCubic(step / 40f)
            assertTrue("easing must not go backwards", value >= previous - 1e-6f)
            previous = value
        }
    }

    @Test
    fun argbInterpolationKeepsEndpoints() {
        val from = 0xFF000000.toInt()
        val to = 0xFFFFFFFF.toInt()
        assertEquals(from, RenderMath.lerpArgb(from, to, 0f))
        assertEquals(to, RenderMath.lerpArgb(from, to, 1f))
        assertEquals(0xFF808080.toInt(), RenderMath.lerpArgb(from, to, 0.5f))
    }

    @Test
    fun withAlphaReplacesOnlyAlphaChannel() {
        assertEquals(0x80FF0000.toInt(), RenderMath.withAlpha(0x00FF0000, 0.5f))
        assertEquals(0x00AABBCC, RenderMath.withAlpha(0xFFAABBCC.toInt(), 0f))
    }

    @Test
    fun hashIsDeterministicAndInRange() {
        for (seed in 0..256) {
            val first = RenderMath.hash01(seed)
            assertEquals(first, RenderMath.hash01(seed), 0f)
            assertTrue("hash01 must stay in [0,1): $first", first >= 0f && first < 1f)
        }
    }

    @Test
    fun contrastRatioIsHighForBlackAndWhite() {
        val ratio = RenderMath.contrastRatio(0xFFFFFFFF.toInt(), 0xFF000000.toInt())
        assertTrue("expected > 20, got $ratio", ratio > 20f)
    }
}
