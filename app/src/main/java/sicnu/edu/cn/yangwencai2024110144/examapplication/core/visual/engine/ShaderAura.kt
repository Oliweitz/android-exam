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
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class ShaderAura : AuraShader {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shader: RuntimeShader? = null
    private var disabled = false

    init {
        shader = try {
            RuntimeShader(AGSL)
        } catch (error: Throwable) {
            disabled = true
            null
        }
    }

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
            canvas.drawRect(
                cx - radius * 2f,
                cy - radius * 2f,
                cx + radius * 2f,
                cy + radius * 2f,
                paint
            )
            paint.shader = null
            true
        } catch (error: Throwable) {
            disabled = true
            paint.shader = null
            false
        }
    }

    override fun release() {
        shader = null
        disabled = true
        paint.shader = null
    }

    private companion object {
        /**
         * AGSL：以 uCenter 为圆心、uRadius 为尺度的软光晕。
         * 输出预乘 alpha，直接叠加在背景渐变上。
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
