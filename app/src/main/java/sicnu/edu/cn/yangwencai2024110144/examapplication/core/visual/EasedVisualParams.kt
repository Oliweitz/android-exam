package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams

/**
 * 渲染层使用的“缓动参数”。滑杆/预设切换不直接跳变，而是用指数趋近过渡，
 * 既满足预设 morphing，又避免每帧构造 [VisualParams] 产生垃圾。
 */
class EasedVisualParams(initial: VisualParams) {

    var sensitivity = initial.sensitivity
        private set
    var smoothing = initial.smoothing
        private set
    var density = initial.density
        private set
    var glow = initial.glow
        private set
    var lineWidth = initial.lineWidth
        private set
    var motion = initial.motion
        private set

    /** 逐字段夹取而不是 copy()：稳态每帧调用也不产生新对象。 */
    fun approachTo(target: VisualParams, dtSec: Float, tauSec: Float = PARAM_TAU_SEC) {
        sensitivity = RenderMath.approach(
            sensitivity, target.sensitivity.coerceIn(0f, 1f), tauSec, dtSec
        )
        smoothing = RenderMath.approach(
            smoothing, target.smoothing.coerceIn(0f, 1f), tauSec, dtSec
        )
        density = RenderMath.approach(
            density, target.density.coerceIn(0f, 1f), tauSec, dtSec
        )
        glow = RenderMath.approach(glow, target.glow.coerceIn(0f, 1f), tauSec, dtSec)
        lineWidth = RenderMath.approach(
            lineWidth, target.lineWidth.coerceIn(0f, 1f), tauSec, dtSec
        )
        motion = RenderMath.approach(motion, target.motion.coerceIn(0f, 1f), tauSec, dtSec)
    }

    fun snapTo(target: VisualParams) {
        sensitivity = target.sensitivity.coerceIn(0f, 1f)
        smoothing = target.smoothing.coerceIn(0f, 1f)
        density = target.density.coerceIn(0f, 1f)
        glow = target.glow.coerceIn(0f, 1f)
        lineWidth = target.lineWidth.coerceIn(0f, 1f)
        motion = target.motion.coerceIn(0f, 1f)
    }

    private companion object {
        const val PARAM_TAU_SEC = 0.12f
    }
}
