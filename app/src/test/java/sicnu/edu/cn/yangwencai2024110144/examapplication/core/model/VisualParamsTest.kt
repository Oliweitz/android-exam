package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class VisualParamsTest {

    @Test
    fun clampedCapsValuesToZeroOne() {
        val params = VisualParams(
            sensitivity = 3f,
            smoothing = -1f,
            density = 2f,
            glow = -0.5f,
            lineWidth = 1.5f,
            motion = -2f
        ).clamped()

        assertEquals(1f, params.sensitivity)
        assertEquals(0f, params.smoothing)
        assertEquals(1f, params.density)
        assertEquals(0f, params.glow)
        assertEquals(1f, params.lineWidth)
        assertEquals(0f, params.motion)
    }

    @Test
    fun clampedKeepsValidValuesAndEnums() {
        val params = VisualParams(
            style = VisualStyle.RADIAL_HALO,
            palette = PaletteId.NEON,
            sensitivity = 0.2f,
            smoothing = 0.3f,
            density = 0.4f,
            glow = 0.5f,
            lineWidth = 0.6f,
            motion = 0.7f
        ).clamped()

        assertEquals(VisualStyle.RADIAL_HALO, params.style)
        assertEquals(PaletteId.NEON, params.palette)
        assertEquals(0.2f, params.sensitivity)
        assertEquals(0.7f, params.motion)
    }
}
