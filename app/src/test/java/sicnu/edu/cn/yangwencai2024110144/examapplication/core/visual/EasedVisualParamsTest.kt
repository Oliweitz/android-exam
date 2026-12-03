package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import kotlin.math.abs

class EasedVisualParamsTest {

    @Test
    fun approachesTargetSmoothlyAndConverges() {
        val eased = EasedVisualParams(VisualParams())
        val target = VisualParams(
            sensitivity = 1f,
            smoothing = 1f,
            density = 0f,
            glow = 1f,
            lineWidth = 0f,
            motion = 1f
        )
        repeat(240) { eased.approachTo(target, 1f / 60f) }

        assertTrue(abs(eased.sensitivity - 1f) < 0.01f)
        assertTrue(abs(eased.smoothing - 1f) < 0.01f)
        assertTrue(abs(eased.density - 0f) < 0.01f)
        assertTrue(abs(eased.glow - 1f) < 0.01f)
        assertTrue(abs(eased.lineWidth - 0f) < 0.01f)
        assertTrue(abs(eased.motion - 1f) < 0.01f)
    }

    @Test
    fun snapClampsExtremeTargets() {
        val eased = EasedVisualParams(VisualParams())
        eased.snapTo(
            VisualParams(
                sensitivity = 5f,
                smoothing = -1f,
                density = 2f,
                glow = -3f,
                lineWidth = 1.5f,
                motion = -0.1f
            )
        )
        assertEquals(1f, eased.sensitivity, 0f)
        assertEquals(0f, eased.smoothing, 0f)
        assertEquals(1f, eased.density, 0f)
        assertEquals(0f, eased.glow, 0f)
        assertEquals(1f, eased.lineWidth, 0f)
        assertEquals(0f, eased.motion, 0f)
    }

    @Test
    fun approachStartsFromProvidedParams() {
        val eased = EasedVisualParams(VisualParams())
        assertEquals(0.55f, eased.sensitivity, 0f)
    }
}
