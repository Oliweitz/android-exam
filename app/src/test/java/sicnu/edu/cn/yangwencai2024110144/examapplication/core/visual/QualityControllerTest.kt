package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality

/**
 * QualityController 回归测试：AUTO 的升降档时机、固定档位不受帧耗时影响，
 * 以及中间区间不抖动（滞回）、各档位资源上限单调递减。
 *
 * 注意：控制器以 60 帧为一个统计窗口，所以测试里的 repeat 次数都是 60 的倍数。
 */
class QualityControllerTest {

    /** AUTO 从均衡档起步，保证首帧画面质量与资源占用平衡。 */
    @Test
    fun autoStartsAtBalanced() {
        val controller = QualityController()
        assertEquals(QualityTier.BALANCED, controller.profile.tier)
    }

    /** 固定高清档：即使帧耗时一直很差，也不会自动降档。 */
    @Test
    fun fixedQualityIgnoresFrameTimes() {
        val controller = QualityController()
        controller.setSetting(RenderQuality.HIGH)
        repeat(360) { controller.onFrame(30f) }
        assertEquals(QualityTier.HIGH, controller.profile.tier)
        assertEquals(1f, controller.profile.renderScale, 0f)
    }

    /** 慢窗口需要连续两个才降档：一个慢窗口不足以触发。 */
    @Test
    fun autoDowngradesOnlyAfterTwoSlowWindows() {
        val controller = QualityController()
        repeat(60) { controller.onFrame(24f) }
        assertEquals(QualityTier.BALANCED, controller.profile.tier)

        repeat(60) { controller.onFrame(24f) }
        assertEquals(QualityTier.PERFORMANCE, controller.profile.tier)
        assertEquals(0.72f, controller.profile.renderScale, 0f)
    }

    /**
     * 升档更谨慎：需要连续 4 个快窗口。
     * 先降到性能档，再持续快帧 → 均衡，再持续快帧 → 高清。
     */
    @Test
    fun autoUpgradesAfterSustainedFastWindows() {
        val controller = QualityController()
        repeat(120) { controller.onFrame(24f) }
        assertEquals(QualityTier.PERFORMANCE, controller.profile.tier)

        repeat(240) { controller.onFrame(8f) }
        assertEquals(QualityTier.BALANCED, controller.profile.tier)

        repeat(240) { controller.onFrame(8f) }
        assertEquals(QualityTier.HIGH, controller.profile.tier)
    }

    /** p95 落在慢/快阈值之间时，升降计数清零，档位保持不变（防抖）。 */
    @Test
    fun noFlappingWhenFrameTimeSitsBetweenThresholds() {
        val controller = QualityController()
        repeat(360) { controller.onFrame(16f) }
        assertEquals(QualityTier.BALANCED, controller.profile.tier)
    }

    /** 档位越低，分辨率/粒子/历史/光晕资源越少；性能档关闭 AGSL。 */
    @Test
    fun qualityProfilesScaleResourcesDown() {
        val high = QualityProfile.forTier(QualityTier.HIGH)
        val balanced = QualityProfile.forTier(QualityTier.BALANCED)
        val performance = QualityProfile.forTier(QualityTier.PERFORMANCE)
        assertEquals(1f, high.renderScale, 0f)
        assertEquals(1f, balanced.renderScale, 0f)
        assertEquals(0.72f, performance.renderScale, 0f)
        assertTrue(high.particleCap > balanced.particleCap)
        assertTrue(balanced.particleCap > performance.particleCap)
        assertTrue(high.ridgeHistory > performance.ridgeHistory)
        assertTrue(!performance.agsl)
    }
}
