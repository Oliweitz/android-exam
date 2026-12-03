package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath
import kotlin.math.sin

/**
 * 画风一：呼吸线。
 *
 * 波形折线经二次贝塞尔平滑，叠加呼吸位移、光晕层与节拍脉冲；
 * 弹簧感来自帧率无关的指数趋近而不是帧计数，低帧率下也不会改变手感。
 */
class BreathingLineRenderer : VisualRenderer {

    override val style: VisualStyle = VisualStyle.BREATHING_LINE

    private val linePath = Path()
    private val fillPath = Path()

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(corePaint)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var level = 0f
    private var burst = 0f
    private var lastBeatSequence = 0L

    override fun draw(canvas: Canvas, ctx: RenderContext) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        val dt = ctx.dtSec

        if (ctx.frame.beatSequence != lastBeatSequence) {
            lastBeatSequence = ctx.frame.beatSequence
            burst = 1f
        }
        burst = RenderMath.approach(burst, 0f, 0.18f, dt)
        val target = ctx.frame.level * (0.55f + ctx.sensitivity * 0.9f)
        level = RenderMath.approach(level, target, 0.35f, dt)

        val motion = if (ctx.reducedMotion) 0f else ctx.motion
        val time = ctx.timeSec
        val breatheSpeed = 0.9f + motion * 0.5f
        val breathe = (sin(time * breatheSpeed) + 1f) * 0.5f
        val centerY = height * 0.52f + sin(time * 0.35f) * height * 0.010f * motion
        val amplitude = height *
            (0.05f + level * 0.22f + breathe * 0.012f * motion) *
            (1f + burst * 0.25f)

        val samples = ctx.frame.waveform
        val count = samples.size
        if (count == 0) return

        linePath.reset()
        fillPath.reset()

        var prevX = 0f
        var prevY = centerY + samples[0] * amplitude +
            breathOffset(0, time, motion, height)
        linePath.moveTo(prevX, prevY)
        fillPath.moveTo(prevX, height)
        fillPath.lineTo(prevX, prevY)

        var i = SAMPLE_STEP
        while (i < count) {
            val x = width * i / (count - 1).toFloat()
            val y = centerY + samples[i] * amplitude +
                breathOffset(i, time, motion, height)
            val midX = (prevX + x) * 0.5f
            val midY = (prevY + y) * 0.5f
            linePath.quadTo(prevX, prevY, midX, midY)
            fillPath.quadTo(prevX, prevY, midX, midY)
            prevX = x
            prevY = y
            i += SAMPLE_STEP
        }
        linePath.lineTo(prevX, prevY)
        fillPath.lineTo(prevX, prevY)
        fillPath.lineTo(prevX, height)
        fillPath.close()

        fillPaint.color = RenderMath.withAlpha(
            ctx.palette.accent,
            0.05f + level * 0.10f
        )
        canvas.drawPath(fillPath, fillPaint)

        val strokeBase = 1.2f + ctx.lineWidth * 4.8f
        for (pass in 0 until ctx.quality.glowPasses) {
            glowPaint.strokeWidth =
                strokeBase * (2.2f + pass * 2.6f + ctx.glow * 3f)
            glowPaint.color = RenderMath.withAlpha(
                if (pass % 2 == 0) ctx.palette.glow else ctx.palette.accent,
                (0.10f + ctx.glow * 0.13f) / (pass + 1)
            )
            canvas.drawPath(linePath, glowPaint)
        }

        corePaint.strokeWidth = strokeBase
        corePaint.color = RenderMath.withAlpha(ctx.palette.line, 0.95f)
        canvas.drawPath(linePath, corePaint)

        corePaint.strokeWidth = strokeBase * 0.38f
        corePaint.color = RenderMath.withAlpha(
            0xFFFFFFFF.toInt(),
            0.28f + level * 0.30f
        )
        canvas.drawPath(linePath, corePaint)
    }

    private fun breathOffset(
        index: Int,
        time: Float,
        motion: Float,
        height: Float
    ): Float {
        if (motion <= 0f) return 0f
        return sin(time * 1.4f + index * 0.012f) * height * 0.006f * motion
    }

    override fun reset() {
        level = 0f
        burst = 0f
        lastBeatSequence = 0L
        linePath.reset()
        fillPath.reset()
    }

    private companion object {
        const val SAMPLE_STEP = 4
    }
}
