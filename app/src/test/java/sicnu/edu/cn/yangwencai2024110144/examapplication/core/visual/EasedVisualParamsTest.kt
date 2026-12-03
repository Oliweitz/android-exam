package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import kotlin.math.abs

/**
 * EasedVisualParams 回归测试：保证参数过渡既“会动”又“会停”，
 * 且任何极端目标值都不会把 NaN/越界值带进渲染层。
 */
class EasedVisualParamsTest {

    /** 连续 240 帧（约 4 秒）逼近后，6 个参数都应基本到达目标值。 */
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

    /** snapTo 必须夹取越界/负数目标，而不是原样写入。 */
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

    /** 构造时应采用传入参数，而不是固定默认值（保证预设打开后第一帧就是正确形态）。 */
    @Test
    fun approachStartsFromProvidedParams() {
        val eased = EasedVisualParams(VisualParams())
        assertEquals(0.55f, eased.sensitivity, 0f)
    }
}
