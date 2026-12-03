package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RenderMath 回归测试：缓动的端点/单调性、ARGB 插值端点、alpha 替换、
 * 确定性伪随机与 WCAG 对比度。这些是所有画风共享的底层数学，出错会全局跑偏。
 */
class RenderMathTest {

    /** 缓动曲线必须精确从 0 到 1，否则过渡开始/结束会“跳一下”。 */
    @Test
    fun easingStartsAtZeroAndEndsAtOne() {
        assertEquals(0f, RenderMath.easeInOutCubic(0f), 1e-6f)
        assertEquals(1f, RenderMath.easeInOutCubic(1f), 1e-6f)
        assertEquals(0f, RenderMath.smoothStep(0f), 1e-6f)
        assertEquals(1f, RenderMath.smoothStep(1f), 1e-6f)
    }

    /** 缓动必须单调不减，避免视觉元素在过渡中“倒退”。 */
    @Test
    fun easingIsMonotonic() {
        var previous = -1f
        for (step in 0..40) {
            val value = RenderMath.easeInOutCubic(step / 40f)
            assertTrue("easing must not go backwards", value >= previous - 1e-6f)
            previous = value
        }
    }

    /** 颜色插值端点必须精确等于输入色，中点应得到中性灰（含四舍五入）。 */
    @Test
    fun argbInterpolationKeepsEndpoints() {
        val from = 0xFF000000.toInt()
        val to = 0xFFFFFFFF.toInt()
        assertEquals(from, RenderMath.lerpArgb(from, to, 0f))
        assertEquals(to, RenderMath.lerpArgb(from, to, 1f))
        assertEquals(0xFF808080.toInt(), RenderMath.lerpArgb(from, to, 0.5f))
    }

    /** withAlpha 只能替换透明度，RGB 必须原样保留。 */
    @Test
    fun withAlphaReplacesOnlyAlphaChannel() {
        assertEquals(0x80FF0000.toInt(), RenderMath.withAlpha(0x00FF0000, 0.5f))
        assertEquals(0x00AABBCC, RenderMath.withAlpha(0xFFAABBCC.toInt(), 0f))
    }

    /** hash01 必须可复现且落在 [0,1)，否则粒子/视觉基线无法复现。 */
    @Test
    fun hashIsDeterministicAndInRange() {
        for (seed in 0..256) {
            val first = RenderMath.hash01(seed)
            assertEquals(first, RenderMath.hash01(seed), 0f)
            assertTrue("hash01 must stay in [0,1): $first", first >= 0f && first < 1f)
        }
    }

    /** 黑白对比度应远高于 WCAG 的 4.5，作为对比度公式的基准校验。 */
    @Test
    fun contrastRatioIsHighForBlackAndWhite() {
        val ratio = RenderMath.contrastRatio(0xFFFFFFFF.toInt(), 0xFF000000.toInt())
        assertTrue("expected > 20, got $ratio", ratio > 20f)
    }
}
