package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams

/**
 * 渲染层使用的“缓动参数”。滑杆/预设切换不直接跳变，而是用指数趋近过渡，
 * 既满足预设 morphing，又避免每帧构造 [VisualParams] 产生垃圾。
 *
 * 与 [VisualParams] 的区别：
 * - VisualParams 是“目标值”（不可变，来自 UI/预设）；
 * - EasedVisualParams 是“当前值”（可变，逐帧逼近目标）。
 *
 * 六个字段一一对应 6 个参数；[approachTo] 每帧调用一次，
 * [snapTo] 用于减少动效/立即切换。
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

    /**
     * 让当前值向目标值指数逼近。
     *
     * 逐字段夹取而不是 copy()：稳态每帧调用也不产生新对象。
     * [tauSec] 是时间常数，默认 120ms，让滑杆拖动有一点“惯性”但不拖沓。
     */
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

    /** 立即对齐目标值（减少动效模式、初始化或重置时使用）。 */
    fun snapTo(target: VisualParams) {
        sensitivity = target.sensitivity.coerceIn(0f, 1f)
        smoothing = target.smoothing.coerceIn(0f, 1f)
        density = target.density.coerceIn(0f, 1f)
        glow = target.glow.coerceIn(0f, 1f)
        lineWidth = target.lineWidth.coerceIn(0f, 1f)
        motion = target.motion.coerceIn(0f, 1f)
    }

    private companion object {
        /** 参数过渡时间常数（秒）：约 3 个时间常数（360ms）基本到位。 */
        const val PARAM_TAU_SEC = 0.12f
    }
}
