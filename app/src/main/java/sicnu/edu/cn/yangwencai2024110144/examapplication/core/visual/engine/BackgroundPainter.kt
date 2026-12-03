package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath

/**
 * 画布底色：斜向深空渐变 + 中心极光 + 边缘暗角。
 *
 * 大面积底色与光晕由所有画风共享，四种画风只负责自己的“主体”。
 * shader 只在尺寸或配色真正变化时重建；稳态绘制不再分配。
 *
 * 绘制顺序（从后到前）：
 * 1. 左上→右下的背景线性渐变；
 * 2. 四周暗角（径向渐变，把视线压向中心）；
 * 3. 中心光晕：优先 AGSL，失败则回退 Canvas 径向渐变。
 * 先画暗角再画光晕，可以避免光晕被暗角压暗。
 */
class BackgroundPainter {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var baseShader: LinearGradient? = null
    private var auraShader: RadialGradient? = null
    private var vignetteShader: RadialGradient? = null

    // ---- shader 缓存键：只有这些值变化才重建，避免每帧 new Shader ----
    private var cacheWidth = -1
    private var cacheHeight = -1
    private var cacheTop = 0
    private var cacheBottom = 0
    private var cacheGlow = 0
    private var auraCacheGlow = 0
    private var auraCacheRadius = -1f
    private var vignetteCacheWidth = -1
    private var vignetteCacheHeight = -1

    /**
     * 绘制背景三件套。
     *
     * @param aura AGSL 光晕实现；null 或返回 false 时使用 Canvas 径向渐变回退
     */
    fun draw(canvas: Canvas, ctx: RenderContext, aura: AuraShader?) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        ensureBaseShader(ctx)

        basePaint.shader = baseShader
        canvas.drawRect(0f, 0f, width, height, basePaint)
        basePaint.shader = null

        ensureVignetteShader(ctx)
        vignettePaint.shader = vignetteShader
        canvas.drawRect(0f, 0f, width, height, vignettePaint)
        vignettePaint.shader = null

        // 光晕中心略高于画面中心（0.44h），视觉上更接近“地平线之上的极光”。
        val cx = width * 0.5f
        val cy = height * 0.44f
        val radius = ctx.minDimension * (0.52f + ctx.glow * 0.20f)
        // 强度由 glow 参数主导，音频 level 提供一点呼吸感；上限 0.7 防止糊成一片。
        val intensity =
            (0.18f + ctx.glow * 0.30f + ctx.frame.level * 0.12f).coerceIn(0f, 0.7f)

        val drawn = if (ctx.quality.agsl) {
            aura?.draw(canvas, cx, cy, radius, ctx.palette, intensity, ctx.timeSec) == true
        } else {
            false
        }
        if (!drawn) {
            // 回退：单层径向渐变（glow → accent → 透明），alpha 由强度乘出来。
            ensureAuraShader(ctx, radius)
            auraPaint.shader = auraShader
            auraPaint.alpha = (intensity * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, radius, auraPaint)
            auraPaint.alpha = 255
            auraPaint.shader = null
        }
    }

    /** 释放所有 shader 与缓存；页面销毁时调用。 */
    fun release() {
        baseShader = null
        auraShader = null
        vignetteShader = null
        cacheWidth = -1
        cacheHeight = -1
        cacheTop = 0
        cacheBottom = 0
        cacheGlow = 0
        auraCacheGlow = 0
        auraCacheRadius = -1f
        vignetteCacheWidth = -1
        vignetteCacheHeight = -1
    }

    /** 背景渐变只依赖尺寸与起止色；这四者都没变就复用旧 shader。 */
    private fun ensureBaseShader(ctx: RenderContext) {
        if (baseShader != null &&
            cacheWidth == ctx.width &&
            cacheHeight == ctx.height &&
            cacheTop == ctx.palette.backgroundTop &&
            cacheBottom == ctx.palette.backgroundBottom
        ) {
            return
        }
        baseShader = LinearGradient(
            0f,
            0f,
            ctx.width.toFloat(),
            ctx.height.toFloat(),
            ctx.palette.backgroundTop,
            ctx.palette.backgroundBottom,
            Shader.TileMode.CLAMP
        )
        cacheWidth = ctx.width
        cacheHeight = ctx.height
        cacheTop = ctx.palette.backgroundTop
        cacheBottom = ctx.palette.backgroundBottom
    }

    /** 回退光晕只依赖 glow 颜色与半径（尺寸变化会体现为半径变化）。 */
    private fun ensureAuraShader(ctx: RenderContext, radius: Float) {
        if (auraShader != null && auraCacheGlow == ctx.palette.glow && auraCacheRadius == radius) {
            return
        }
        auraShader = RadialGradient(
            ctx.width * 0.5f,
            ctx.height * 0.44f,
            radius,
            intArrayOf(
                RenderMath.withAlpha(ctx.palette.glow, 0.9f),
                RenderMath.withAlpha(ctx.palette.accent, 0.28f),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        auraCacheGlow = ctx.palette.glow
        auraCacheRadius = radius
    }

    /** 暗角只与尺寸有关；中心透明、边缘渐暗，最多压到约 29% 黑。 */
    private fun ensureVignetteShader(ctx: RenderContext) {
        if (vignetteShader != null &&
            vignetteCacheWidth == ctx.width &&
            vignetteCacheHeight == ctx.height
        ) {
            return
        }
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        vignetteShader = RadialGradient(
            width * 0.5f,
            height * 0.5f,
            maxOf(width, height) * 0.78f,
            intArrayOf(Color.TRANSPARENT, 0x00000000, 0x4A000000),
            floatArrayOf(0.35f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        vignetteCacheWidth = ctx.width
        vignetteCacheHeight = ctx.height
    }

}
