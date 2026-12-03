package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.QualityTier
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath
import kotlin.math.cos
import kotlin.math.sin

/**
 * 画风四：环形声纹。
 *
 * 极坐标波形 + 三圈旋转相位 + 节拍扩散环。频段沿圆周映射成声纹轮廓，
 * 第三个环使用波形让线条更“有机”。
 */
class RadialHaloRenderer : VisualRenderer {

    override val style: VisualStyle = VisualStyle.RADIAL_HALO

    private val ringPath = Path()
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(strokePaint)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val pulseAge = FloatArray(PULSE_COUNT) { 1f }
    private var pulseCursor = 0
    private var lastBeatSequence = 0L
    private var rotation = 0f
    private var level = 0f

    override fun draw(canvas: Canvas, ctx: RenderContext) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        val dt = ctx.dtSec

        level = RenderMath.approach(level, ctx.frame.level, 0.25f, dt)

        if (ctx.frame.beatSequence != lastBeatSequence) {
            lastBeatSequence = ctx.frame.beatSequence
            pulseAge[pulseCursor] = 0f
            pulseCursor = (pulseCursor + 1) % PULSE_COUNT
        }
        if (!ctx.reducedMotion) {
            rotation += dt * (0.25f + ctx.motion * 0.9f)
            for (i in pulseAge.indices) {
                if (pulseAge[i] < 1f) {
                    pulseAge[i] = (pulseAge[i] + dt / PULSE_DURATION_SEC).coerceAtMost(1f)
                }
            }
        }

        val cx = width * 0.5f
        val cy = height * 0.46f
        val base = ctx.minDimension * 0.20f

        for (pass in 0 until ctx.quality.glowPasses) {
            fillPaint.color = RenderMath.withAlpha(
                ctx.palette.glow,
                (0.045f + level * 0.05f) / (pass + 1)
            )
            canvas.drawCircle(cx, cy, base * (1.5f + pass * 0.65f), fillPaint)
        }

        val segments = if (ctx.quality.tier == QualityTier.PERFORMANCE) 64 else 96
        val bins = ctx.frame.spectrum.size
        val waves = ctx.frame.waveform.size
        if (bins == 0 || waves == 0) return

        for (ring in 0 until 3) {
            ringPath.reset()
            val direction = if (ring == 1) -1f else 1f
            val ringBase = base * (1f + ring * 0.22f)
            for (seg in 0..segments) {
                val angle = seg / segments.toFloat() * TWO_PI +
                    rotation * direction * (1f + ring * 0.2f)
                val bin = ctx.frame.spectrum[(seg * bins / segments) % bins]
                val wave = if (ring == 2) {
                    ctx.frame.waveform[(seg * waves / segments) % waves]
                } else {
                    0f
                }
                val modulation = bin * (0.35f + ctx.sensitivity * 0.9f) *
                    (1f + ring * 0.15f) + wave * 0.25f
                val radius = ringBase * (1f + modulation * 0.55f) +
                    level * base * 0.10f
                val x = cx + cos(angle) * radius
                val y = cy + sin(angle) * radius
                if (seg == 0) ringPath.moveTo(x, y) else ringPath.lineTo(x, y)
            }
            ringPath.close()

            val color = when (ring) {
                1 -> ctx.palette.accent
                2 -> ctx.palette.glow
                else -> ctx.palette.line
            }
            glowPaint.strokeWidth = 5f + ctx.glow * 12f * (1f - ring * 0.2f)
            glowPaint.color = RenderMath.withAlpha(color, 0.10f + ctx.glow * 0.12f)
            canvas.drawPath(ringPath, glowPaint)

            strokePaint.strokeWidth = (1.1f + ctx.lineWidth * 4f) * (1.15f - ring * 0.15f)
            strokePaint.color = RenderMath.withAlpha(color, 0.90f - ring * 0.20f)
            canvas.drawPath(ringPath, strokePaint)
        }

        fillPaint.color = RenderMath.withAlpha(
            ctx.palette.line,
            0.50f + level * 0.40f
        )
        canvas.drawCircle(cx, cy, base * 0.05f + level * base * 0.05f, fillPaint)

        if (!ctx.reducedMotion) {
            for (i in pulseAge.indices) {
                val age = pulseAge[i]
                if (age >= 1f) continue
                val radius = base * (1.25f + age * 2.5f)
                strokePaint.strokeWidth = 1.5f + (1f - age) * 2f
                strokePaint.color = RenderMath.withAlpha(
                    ctx.palette.accent,
                    (1f - age) * 0.35f * ctx.glow
                )
                canvas.drawCircle(cx, cy, radius, strokePaint)
            }
        }
    }

    override fun reset() {
        pulseAge.fill(1f)
        pulseCursor = 0
        lastBeatSequence = 0L
        rotation = 0f
        level = 0f
        ringPath.reset()
    }

    private companion object {
        const val PULSE_COUNT = 4
        const val PULSE_DURATION_SEC = 1.6f
        const val TWO_PI = 6.2831855f
    }
}
