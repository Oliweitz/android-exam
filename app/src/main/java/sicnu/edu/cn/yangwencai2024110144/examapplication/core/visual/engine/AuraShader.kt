package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas

/**
 * 光晕 shader 的抽象。API 33+ 由 AGSL [ShaderAura] 实现；
 * 低版本或 shader 编译失败时返回 false，由 Canvas 多层径向渐变回退。
 *
 * 单独抽出接口，使 [BackgroundPainter] 与低版本代码完全不引用 RuntimeShader 类型。
 */
interface AuraShader {
    /**
     * @return true 表示已经用 shader 画好；false 表示调用方应走 Canvas 回退。
     */
    fun draw(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        palette: ActivePalette,
        intensity: Float,
        timeSec: Float
    ): Boolean

    fun release()
}
