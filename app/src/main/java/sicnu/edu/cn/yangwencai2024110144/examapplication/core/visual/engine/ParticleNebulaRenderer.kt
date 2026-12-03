package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.ParticlePool
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath

/**
 * 画风三：星尘粒子。
 *
 * 固定粒子池 + 旋涡力场；节拍触发从中心向外爆发，粒子数量随画质与
 * density 参数缩放。粒子坐标归一化，天然适配任意截图/海报比例。
 */
class ParticleNebulaRenderer : VisualRenderer {

    override val style: VisualStyle = VisualStyle.PARTICLE_NEBULA

    private val pool = ParticlePool()
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hazePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val wavePath = Path()

    private var lastCap = -1
    private var lastDensity = -1f

    override fun draw(canvas: Canvas, ctx: RenderContext) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        val minDimension = ctx.minDimension

        val cap = ctx.quality.particleCap
        val targetActive =
            (cap * (0.30f + ctx.density * 0.70f)).toInt().coerceIn(6, cap)
        if (lastCap != cap || lastDensity != ctx.density || pool.activeCount != targetActive) {
            pool.setActiveCount(targetActive)
            lastCap = cap
            lastDensity = ctx.density
        }
        pool.update(
            dtSec = ctx.dtSec,
            motion = ctx.motion,
            level = ctx.frame.level,
            beatSequence = ctx.frame.beatSequence,
            reducedMotion = ctx.reducedMotion
        )

        val cx = width * 0.5f
        val cy = height * 0.47f
        val level = ctx.frame.level

        hazePaint.color = RenderMath.withAlpha(ctx.palette.glow, 0.035f + level * 0.05f)
        canvas.drawCircle(cx, cy, minDimension * (0.30f + level * 0.12f), hazePaint)
        hazePaint.color = RenderMath.withAlpha(ctx.palette.accent, 0.030f + level * 0.045f)
        canvas.drawCircle(width * 0.32f, height * 0.38f, minDimension * 0.18f, hazePaint)
        canvas.drawCircle(width * 0.70f, height * 0.60f, minDimension * 0.14f, hazePaint)

        val radiusBase = minDimension *
            (0.0016f + ctx.glow * 0.0012f) *
            (0.7f + level * 1.1f)
        for (i in 0 until pool.activeCount) {
            val alpha = (0.16f + pool.life[i] * 0.55f) * (0.45f + level * 0.55f)
            dotPaint.color = RenderMath.withAlpha(
                when {
                    i % 5 == 0 -> ctx.palette.glow
                    i % 3 == 0 -> ctx.palette.line
                    else -> ctx.palette.accent
                },
                alpha
            )
            val radius = radiusBase * (0.55f + pool.size[i] * 1.25f)
            canvas.drawCircle(pool.x[i] * width, pool.y[i] * height, radius, dotPaint)
        }

        wavePath.reset()
        val samples = ctx.frame.waveform
        val count = samples.size
        if (count == 0) return
        val amplitude = height * (0.05f + level * 0.14f)
        var prevX = 0f
        var prevY = height * 0.5f + samples[0] * amplitude
        wavePath.moveTo(prevX, prevY)
        var i = 4
        while (i < count) {
            val x = width * i / (count - 1).toFloat()
            val y = height * 0.5f + samples[i] * amplitude
            wavePath.quadTo(prevX, prevY, (prevX + x) * 0.5f, (prevY + y) * 0.5f)
            prevX = x
            prevY = y
            i += 4
        }
        wavePath.lineTo(prevX, prevY)
        wavePaint.strokeWidth = 1f + ctx.lineWidth * 2.4f
        wavePaint.color = RenderMath.withAlpha(
            ctx.palette.line,
            0.18f + level * 0.30f
        )
        canvas.drawPath(wavePath, wavePaint)
    }

    override fun reset() {
        pool.reset()
        lastCap = -1
        lastDensity = -1f
        wavePath.reset()
    }
}
