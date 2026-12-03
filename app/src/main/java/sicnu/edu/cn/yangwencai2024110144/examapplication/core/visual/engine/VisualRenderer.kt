package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle

/**
 * 画风策略接口。四种画风是四个独立策略，共享配色/缓动/粒子池/画质预算，
 * 不允许写成四个复制粘贴的巨型 onDraw。
 *
 * 实现约定：
 * - 稳态 [draw] 不分配新对象，只读写自身预分配字段与 [RenderContext]；
 * - 渲染器不持有业务状态（曲目、播放进度等），画布只负责“把一帧画出来”；
 * - [RenderContext] 每帧由 VisualizerView 原地更新，渲染器只读不写。
 */
interface VisualRenderer {

    /** 本策略对应的画风枚举，VisualizerView 用它的 ordinal 选择渲染器。 */
    val style: VisualStyle

    /**
     * 绘制一帧。
     *
     * @param canvas 目标画布（屏幕或离屏位图，坐标系与 [RenderContext.width]/height 一致）
     * @param ctx 本帧的只读上下文：尺寸、时间、音频快照、缓动参数、配色与画质预算
     */
    fun draw(canvas: Canvas, ctx: RenderContext)

    /** 页面销毁或显式释放时调用，清空历史缓冲。 */
    fun reset()
}
