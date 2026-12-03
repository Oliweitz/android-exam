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
 */
class BackgroundPainter {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var baseShader: LinearGradient? = null
    private var auraShader: RadialGradient? = null
    private var vignetteShader: RadialGradient? = null

    private var cacheWidth = -1
    private var cacheHeight = -1
    private var cacheTop = 0
    private var cacheBottom = 0
    private var cacheGlow = 0
    private var auraCacheGlow = 0
    private var auraCacheRadius = -1f
    private var vignetteCacheWidth = -1
    private var vignetteCacheHeight = -1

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

        val cx = width * 0.5f
        val cy = height * 0.44f
        val radius = ctx.minDimension * (0.52f + ctx.glow * 0.20f)
        val intensity =
            (0.18f + ctx.glow * 0.30f + ctx.frame.level * 0.12f).coerceIn(0f, 0.7f)

        val drawn = if (ctx.quality.agsl) {
            aura?.draw(canvas, cx, cy, radius, ctx.palette, intensity, ctx.timeSec) == true
        } else {
            false
        }
        if (!drawn) {
            ensureAuraShader(ctx, radius)
            auraPaint.shader = auraShader
            auraPaint.alpha = (intensity * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, radius, auraPaint)
            auraPaint.alpha = 255
            auraPaint.shader = null
        }
    }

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
