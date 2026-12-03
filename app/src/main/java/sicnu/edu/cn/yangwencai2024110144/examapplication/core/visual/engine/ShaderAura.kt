package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath

/**
 * API 33+ 的 AGSL 光晕：径向衰减 + 双色混合 + 缓慢呼吸。
 *
 * 只在构造时编译一次；uniform 逐帧更新复用 shader 对象。任何编译/绘制异常
 * 都会关闭自身并回退到 Canvas 版本，绝不让花屏或崩溃影响主链路。
 *
 * 性能考虑：光晕是一个覆盖 2r×2r 的矩形，而不是逐像素 CPU 计算；
 * 片元着色器只在 GPU 上跑一次，比 Canvas 多层径向渐变更便宜。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class ShaderAura : AuraShader {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shader: RuntimeShader? = null
    private var disabled = false

    init {
        // 编译失败（设备驱动/AGSL 语法/系统实现差异）时直接禁用，回退 Canvas。
        shader = try {
            RuntimeShader(AGSL)
        } catch (error: Throwable) {
            disabled = true
            null
        }
    }

    /**
     * 更新 uniform 并绘制光晕矩形。
     *
     * 每帧要更新的只有中心、半径、两个颜色、强度与时间；颜色用
     * `RenderMath.red/green/blue` 转成 0..1 的 vec3，避免在 shader 里做 sRGB 解码。
     *
     * @return true 表示绘制成功；false 表示调用方应使用 Canvas 径向渐变回退。
     */
    override fun draw(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        palette: ActivePalette,
        intensity: Float,
        timeSec: Float
    ): Boolean {
        val current = shader ?: return false
        if (disabled || radius < 1f) return false
        return try {
            current.setFloatUniform("uCenter", cx, cy)
            current.setFloatUniform("uRadius", radius)
            current.setFloatUniform(
                "uColorA",
                RenderMath.red(palette.accent),
                RenderMath.green(palette.accent),
                RenderMath.blue(palette.accent)
            )
            current.setFloatUniform(
                "uColorB",
                RenderMath.red(palette.glow),
                RenderMath.green(palette.glow),
                RenderMath.blue(palette.glow)
            )
            current.setFloatUniform("uIntensity", intensity.coerceIn(0f, 1f))
            current.setFloatUniform("uTime", timeSec)
            paint.shader = current
            paint.alpha = 255
            // 高斯衰减在 1.5r 处已经降到约 0.004（几乎不可见），
            // 因此画 1.5r 的正方形而不是 2r，减少约 44% 的片元填充（更不容易掉帧）。
            canvas.drawRect(
                cx - radius * 1.5f,
                cy - radius * 1.5f,
                cx + radius * 1.5f,
                cy + radius * 1.5f,
                paint
            )
            paint.shader = null
            true
        } catch (error: Throwable) {
            // 运行时驱动异常：永久禁用本实例，让 BackgroundPainter 走回退路径。
            disabled = true
            paint.shader = null
            false
        }
    }

    /** 释放 shader 引用；之后所有 draw 都会返回 false，由 Canvas 回退接管。 */
    override fun release() {
        shader = null
        disabled = true
        paint.shader = null
    }

    private companion object {
        /**
         * AGSL：以 uCenter 为圆心、uRadius 为尺度的软光晕。
         * 输出预乘 alpha，直接叠加在背景渐变上。
         *
         * 计算步骤：
         * 1. 把片元坐标换算成以 uCenter 为原点、uRadius 为单位的坐标 p；
         * 2. dist = |p|，用高斯衰减 exp(-dist²·2.4) 得到柔和光斑；
         * 3. 叠加一个随时间缓慢呼吸的亮度，以及一条缓慢流动的双色“丝带”；
         * 4. 颜色在 uColorA/uColorB 之间按丝带值混合，alpha 由衰减×强度×呼吸决定。
         */
        const val AGSL = """
            uniform float2 uCenter;
            uniform float uRadius;
            uniform float3 uColorA;
            uniform float3 uColorB;
            uniform float uIntensity;
            uniform float uTime;

            half4 main(float2 fragCoord) {
                float2 p = (fragCoord - uCenter) / max(uRadius, 1.0);
                float dist = length(p);
                float falloff = exp(-dist * dist * 2.4);
                float breathe = 0.82 + 0.18 * sin(uTime * 1.1);
                float ribbon = 0.5 + 0.5 * sin(p.x * 2.2 + uTime * 0.35) *
                    cos(p.y * 1.7 - uTime * 0.22);
                float3 color = mix(uColorA, uColorB, clamp(ribbon, 0.0, 1.0));
                float alpha = clamp(falloff * uIntensity * breathe, 0.0, 1.0);
                return half4(color * alpha, alpha);
            }
        """
    }
}
