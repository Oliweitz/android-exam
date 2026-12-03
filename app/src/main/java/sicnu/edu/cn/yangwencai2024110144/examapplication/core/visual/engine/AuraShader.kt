package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas

/**
 * 光晕 shader 的抽象。API 33+ 由 AGSL [ShaderAura] 实现；
 * 低版本或 shader 编译失败时返回 false，由 Canvas 多层径向渐变回退。
 *
 * 单独抽出接口，使 [BackgroundPainter] 与低版本代码完全不引用 RuntimeShader 类型。
 * 这样低版本 APK 不会因为类加载 RuntimeShader 而崩溃，回退逻辑也更清晰。
 */
interface AuraShader {
    /**
     * 尝试用 shader 绘制中心光晕。
     *
     * @param canvas 目标画布
     * @param cx/cy 光晕中心（屏幕坐标）
     * @param radius 光晕有效半径
     * @param palette 当前插值配色
     * @param intensity 0..1 强度（受 glow 参数与音频电平影响）
     * @param timeSec 累计时间，用于呼吸/流动
     * @return true 表示已经用 shader 画好；false 表示调用方应走 Canvas 回退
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

    /** 释放 shader 资源；页面销毁时调用。 */
    fun release()
}
