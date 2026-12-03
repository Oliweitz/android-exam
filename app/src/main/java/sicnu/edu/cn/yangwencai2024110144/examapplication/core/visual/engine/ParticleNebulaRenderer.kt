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

    /**
     * 绘制一帧星尘粒子。
     *
     * 步骤：
     * 1. 按画质上限与 density 计算活跃粒子数，只在数量/密度变化时调整粒子池；
     * 2. 推进粒子物理（旋涡力场、节拍爆发、生命周期回收）；
     * 3. 画三团低透明度色雾作为“星云底”；
     * 4. 逐粒子画发光点：颜色按下标轮换三个色角色，透明度随生命与电平；
     * 5. 叠一条低透明度波形线，让粒子画风也保留“声音的形状”。
     */
    override fun draw(canvas: Canvas, ctx: RenderContext) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        val minDimension = ctx.minDimension

        // 活跃粒子数 = 画质上限 × (30%..100%)，由 density 控制；至少留 6 个。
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

        // 中心与两侧的色雾：用两层不同色调叠出“星云”的空间感。
        hazePaint.color = RenderMath.withAlpha(ctx.palette.glow, 0.035f + level * 0.05f)
        canvas.drawCircle(cx, cy, minDimension * (0.30f + level * 0.12f), hazePaint)
        hazePaint.color = RenderMath.withAlpha(ctx.palette.accent, 0.030f + level * 0.045f)
        canvas.drawCircle(width * 0.32f, height * 0.38f, minDimension * 0.18f, hazePaint)
        canvas.drawCircle(width * 0.70f, height * 0.60f, minDimension * 0.14f, hazePaint)

        // 粒子半径基准：短边 × 极小的基础比例，随 glow 与电平放大。
        val radiusBase = minDimension *
            (0.0016f + ctx.glow * 0.0012f) *
            (0.7f + level * 1.1f)
        for (i in 0 until pool.activeCount) {
            // 新生粒子（life 接近 1）更亮，淡出过程自然变暗。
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
            // 归一化坐标映射回画布像素。
            canvas.drawCircle(pool.x[i] * width, pool.y[i] * height, radius, dotPaint)
        }

        // 叠加波形线：与呼吸线共用同一份 256 点快照，每 4 点取样并平滑。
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
