package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.workshop

import org.junit.Assert.assertEquals
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams

class WorkshopParamTest {

    @Test
    fun eachParamMapsBothWays() {
        val values = mapOf(
            WorkshopParam.SENSITIVITY to 0.11f,
            WorkshopParam.SMOOTHING to 0.22f,
            WorkshopParam.DENSITY to 0.33f,
            WorkshopParam.GLOW to 0.44f,
            WorkshopParam.LINE_WIDTH to 0.55f,
            WorkshopParam.MOTION to 0.66f
        )
        var params = VisualParams()
        for ((param, value) in values) {
            params = params.withParam(param, value)
            assertEquals(value, params.valueFor(param), 1e-5f)
        }
    }

    @Test
    fun valuesAreClamped() {
        val high = VisualParams().withParam(WorkshopParam.GLOW, 5f)
        assertEquals(1f, high.glow, 0f)

        val low = VisualParams().withParam(WorkshopParam.MOTION, -2f)
        assertEquals(0f, low.motion, 0f)
    }

    @Test
    fun onlyTargetFieldChanges() {
        val original = VisualParams(sensitivity = 0.2f, smoothing = 0.3f)
        val updated = original.withParam(WorkshopParam.DENSITY, 0.9f)
        assertEquals(0.9f, updated.density, 0f)
        assertEquals(0.2f, updated.sensitivity, 0f)
        assertEquals(0.3f, updated.smoothing, 0f)
    }
}
