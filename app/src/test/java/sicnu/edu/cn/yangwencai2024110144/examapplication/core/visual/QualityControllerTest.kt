package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality

class QualityControllerTest {

    @Test
    fun autoStartsAtBalanced() {
        val controller = QualityController()
        assertEquals(QualityTier.BALANCED, controller.profile.tier)
    }

    @Test
    fun fixedQualityIgnoresFrameTimes() {
        val controller = QualityController()
        controller.setSetting(RenderQuality.HIGH)
        repeat(360) { controller.onFrame(30f) }
        assertEquals(QualityTier.HIGH, controller.profile.tier)
        assertEquals(1f, controller.profile.renderScale, 0f)
    }

    @Test
    fun autoDowngradesOnlyAfterTwoSlowWindows() {
        val controller = QualityController()
        repeat(60) { controller.onFrame(24f) }
        assertEquals(QualityTier.BALANCED, controller.profile.tier)

        repeat(60) { controller.onFrame(24f) }
        assertEquals(QualityTier.PERFORMANCE, controller.profile.tier)
        assertEquals(0.72f, controller.profile.renderScale, 0f)
    }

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

    @Test
    fun noFlappingWhenFrameTimeSitsBetweenThresholds() {
        val controller = QualityController()
        repeat(360) { controller.onFrame(16f) }
        assertEquals(QualityTier.BALANCED, controller.profile.tier)
    }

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
