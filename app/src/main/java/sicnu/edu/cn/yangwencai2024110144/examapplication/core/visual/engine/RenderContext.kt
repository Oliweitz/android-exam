package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.FrameSnapshot
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.QualityProfile
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.VisualPalette

/**
 * 当前帧的插值配色。渲染器只读这里，避免每次配色 morph 都构造新对象。
 *
 * 配色过渡期间由 VisualizerView 每帧调用 [blend] 写入插值结果；
 * 过渡结束后 [set] 直接写入目标配色。
 */
class ActivePalette {
    var backgroundTop: Int = 0
    var backgroundBottom: Int = 0
    var line: Int = 0
    var accent: Int = 0
    var glow: Int = 0

    /** 直接采用一套配色（无过渡）。 */
    fun set(palette: VisualPalette) {
        backgroundTop = palette.backgroundTop
        backgroundBottom = palette.backgroundBottom
        line = palette.line
        accent = palette.accent
        glow = palette.glow
    }

    /** 在两套配色之间按 [t]（0..1）逐通道插值，用于 300ms 的配色切换。 */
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
 *
 * 这里刻意全部使用 var + 原地赋值，而不是每帧 new 一个 data class，
 * 目的是让 60fps 的稳态渲染不产生额外对象。
 *
 * 字段分四组：
 * - 尺寸与时间：由 onDraw/离屏渲染写入；
 * - 6 个视觉参数：来自 EasedVisualParams 的缓动结果（0..1）；
 * - 音频快照 [frame]：由 FrameSnapshot 平滑后的波形/频谱/电平；
 * - [palette] 与 [quality]：本帧实际使用的配色与画质预算。
 */
class RenderContext {
    var width: Int = 0
    var height: Int = 0

    /** 累计相位时间（秒），用于呼吸、旋转、粒子漂移等周期运动。 */
    var timeSec: Float = 0f

    /** 本帧时长（秒），已夹取；冻结/减少动效时为 0。 */
    var dtSec: Float = 0f

    /** 减少动效模式：渲染器应冻结相位/粒子运动，只保留静态形态。 */
    var reducedMotion: Boolean = false

    var sensitivity: Float = 0.55f
    var smoothing: Float = 0.65f
    var density: Float = 0.50f
    var glow: Float = 0.60f
    var lineWidth: Float = 0.50f
    var motion: Float = 0.70f

    /** 本帧画质预算（分辨率缩放/粒子上限/历史层数/光晕层数/AGSL 开关）。 */
    var quality: QualityProfile = QualityProfile.BALANCED

    /** 平滑后的音频快照：waveform(256) / spectrum(64) / level / beatSequence。 */
    val frame = FrameSnapshot()

    /** 本帧插值后的配色。 */
    val palette = ActivePalette()

    /** 画布短边，渲染器用它做与宽高比无关的尺寸基准。 */
    val minDimension: Float
        get() = minOf(width, height).toFloat()

    /** 宽高比（宽/高），海报/横屏时用于调整构图。 */
    val aspect: Float
        get() = if (height == 0) 1f else width.toFloat() / height
}
