package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.FrameSnapshot
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.QualityProfile
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.VisualPalette

/**
 * 当前帧的插值配色。渲染器只读这里，避免每次配色 morph 都构造新对象。
 */
class ActivePalette {
    var backgroundTop: Int = 0
    var backgroundBottom: Int = 0
    var line: Int = 0
    var accent: Int = 0
    var glow: Int = 0

    fun set(palette: VisualPalette) {
        backgroundTop = palette.backgroundTop
        backgroundBottom = palette.backgroundBottom
        line = palette.line
        accent = palette.accent
        glow = palette.glow
    }

    fun blend(from: VisualPalette, to: VisualPalette, t: Float) {
        backgroundTop = RenderMath.lerpArgb(from.backgroundTop, to.backgroundTop, t)
        backgroundBottom = RenderMath.lerpArgb(from.backgroundBottom, to.backgroundBottom, t)
        line = RenderMath.lerpArgb(from.line, to.line, t)
        accent = RenderMath.lerpArgb(from.accent, to.accent, t)
        glow = RenderMath.lerpArgb(from.glow, to.glow, t)
    }
}

/**
 * 一帧渲染所需的全部可变状态。由 [sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.VisualizerView]
 * 每帧原地更新，四个 Renderer 共享同一份上下文：只读、不持有。
 */
class RenderContext {
    var width: Int = 0
    var height: Int = 0
    var timeSec: Float = 0f
    var dtSec: Float = 0f
    var reducedMotion: Boolean = false

    var sensitivity: Float = 0.55f
    var smoothing: Float = 0.65f
    var density: Float = 0.50f
    var glow: Float = 0.60f
    var lineWidth: Float = 0.50f
    var motion: Float = 0.70f

    var quality: QualityProfile = QualityProfile.BALANCED

    val frame = FrameSnapshot()
    val palette = ActivePalette()

    val minDimension: Float
        get() = minOf(width, height).toFloat()

    val aspect: Float
        get() = if (height == 0) 1f else width.toFloat() / height
}
