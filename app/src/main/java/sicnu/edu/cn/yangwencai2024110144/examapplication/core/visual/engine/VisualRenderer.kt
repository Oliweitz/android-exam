package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle

/**
 * 画风策略接口。四种画风是四个独立策略，共享配色/缓动/粒子池/画质预算，
 * 不允许写成四个复制粘贴的巨型 onDraw。
 *
 * 实现约定：稳态 draw 不分配新对象；只读写自身预分配字段与 [RenderContext]。
 */
interface VisualRenderer {
    val style: VisualStyle

    fun draw(canvas: Canvas, ctx: RenderContext)

    /** 页面销毁或显式释放时调用，清空历史缓冲。 */
    fun reset()
}
