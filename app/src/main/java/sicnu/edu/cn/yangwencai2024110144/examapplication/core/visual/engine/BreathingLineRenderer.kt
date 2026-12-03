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

    /**
     * 绘制一帧呼吸线。
     *
     * 步骤：
     * 1. 检测到新节拍时把 [burst] 置 1，然后随时间衰减成一次“脉冲”；
     * 2. 对音频电平做本地平滑，乘上灵敏度得到线幅；
     * 3. 计算呼吸相位/中心漂移/基础振幅（静音时仍有 5% 高度的生命感）；
     * 4. 每 [SAMPLE_STEP] 个采样点取一个波形点，用二次贝塞尔经过相邻点中点连线；
     * 5. 依次画填充、多层光晕、主线、白色高光。
     *
     * 注：所有 Path/Paint 都是成员对象，稳态绘制不分配。
     */
    override fun draw(canvas: Canvas, ctx: RenderContext) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        val dt = ctx.dtSec

        // 节拍只触发一次脉冲：beatSequence 变化即视为新节拍。
        if (ctx.frame.beatSequence != lastBeatSequence) {
            lastBeatSequence = ctx.frame.beatSequence
            burst = 1f
        }
        burst = RenderMath.approach(burst, 0f, 0.18f, dt)
        val target = ctx.frame.level * (0.55f + ctx.sensitivity * 0.9f)
        level = RenderMath.approach(level, target, 0.35f, dt)

        // 减少动效时 motion 强制为 0：只剩音频驱动的形态变化。
        val motion = if (ctx.reducedMotion) 0f else ctx.motion
        val time = ctx.timeSec
        val breatheSpeed = 0.9f + motion * 0.5f
        val breathe = (sin(time * breatheSpeed) + 1f) * 0.5f
        val centerY = height * 0.52f + sin(time * 0.35f) * height * 0.010f * motion

        // 振幅 = 保底线 + 音频电平 + 呼吸微动，再乘节拍脉冲的额外 25%。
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
        // 填充路径从画面底部起笔，最后闭合到右下角，形成“波形下方的光幕”。
        fillPath.moveTo(prevX, height)
        fillPath.lineTo(prevX, prevY)

        var i = SAMPLE_STEP
        while (i < count) {
            val x = width * i / (count - 1).toFloat()
            val y = centerY + samples[i] * amplitude +
                breathOffset(i, time, motion, height)
            // 以 prev 为控制点、两点中点为终点做二次贝塞尔，得到顺滑折线。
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

        // 光晕由宽到窄叠多层：层数随画质，透明度随 glow，越外层越淡。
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

        // 主线之后叠一条更细的白色高光，让线条有“灯管”质感。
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

    /**
     * 沿 x 轴传播的呼吸位移：越靠右相位越滞后，形成轻微“行波”而不是整体上下平移。
     * motion 为 0（减少动效）时直接返回 0，不参与计算。
     */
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
