package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.RenderMath

/**
 * 画风二：频谱山。
 *
 * 64 个对数频段写入固定环形历史缓冲，按透视层叠绘制成多层山脊；
 * 新层更亮更靠前，旧层更高更暗，形成随时间流动的山脉。
 */
class SpectrumRidgeRenderer : VisualRenderer {

    override val style: VisualStyle = VisualStyle.SPECTRUM_RIDGE

    private val bins = AudioFrame.SPECTRUM_SIZE
    private val history = FloatArray(MAX_HISTORY * bins)
    private val smoothed = FloatArray(bins)
    private var writeIndex = 0
    private var filled = 0
    private var pushAccumulator = 1f
    private var beatBoost = 0f
    private var lastBeatSequence = 0L

    private val ridgePath = Path()
    private val fillPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(linePaint)

    /**
     * 绘制一帧频谱山。
     *
     * 1. 节拍到来时抬高 beatBoost，之后指数衰减，让山脊在鼓点上“跳一下”；
     * 2. 每 36ms 把当前频谱平滑后写入一次历史环形缓冲（与屏幕帧率解耦）；
     * 3. 按“由远到近”的顺序绘制可见历史层：远的更高/更暗，近的更低/更亮。
     */
    override fun draw(canvas: Canvas, ctx: RenderContext) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val dt = ctx.dtSec

        if (ctx.frame.beatSequence != lastBeatSequence) {
            lastBeatSequence = ctx.frame.beatSequence
            beatBoost = 1f
        }
        beatBoost = RenderMath.approach(beatBoost, 0f, 0.22f, dt)

        // 固定 36ms 推送一次，避免 120Hz 设备把历史层数迅速吃满。
        pushAccumulator += dt
        if (pushAccumulator >= PUSH_INTERVAL_SEC || filled == 0) {
            pushAccumulator = 0f
            push(ctx)
        }

        // 画质决定最多展示多少层历史；历史还没填满时只画已有的层。
        val visible = minOf(ctx.quality.ridgeHistory, filled)
        if (visible <= 0) return

        for (age in visible - 1 downTo 0) {
            val index = (writeIndex - 1 - age + MAX_HISTORY) % MAX_HISTORY
            drawLayer(canvas, ctx, index, age, visible)
        }
    }

    /**
     * 把当前频谱写入历史。
     *
     * 每个频段先用与 smoothing 相关的时间常数做一阶平滑，再整行拷入环形数组。
     * 平滑能避免单帧频谱抖动导致山脊“毛刺”，也让滑杆调节有连续手感。
     */
    private fun push(ctx: RenderContext) {
        val tau = 0.02f + ctx.smoothing * 0.16f
        val raw = ctx.frame.spectrum
        for (i in 0 until bins) {
            val value = if (i < raw.size) raw[i] else 0f
            smoothed[i] = RenderMath.approach(smoothed[i], value, tau, PUSH_INTERVAL_SEC)
        }
        System.arraycopy(smoothed, 0, history, writeIndex * bins, bins)
        writeIndex = (writeIndex + 1) % MAX_HISTORY
        if (filled < MAX_HISTORY) filled++
    }

    /**
     * 绘制一层山脊。
     *
     * [age] 越大表示越旧、越“远”；[depth] 把 age 归一化到 0..1：
     * - 基线 baseY 从 78% 高度抬到 58%（远层更靠上，形成纵深）；
     * - 峰值与透明度随 depth 衰减（远层更矮、更淡）；
     * - 只给最近的 24% 层画描边/光晕，控制 GPU 开销。
     */
    private fun drawLayer(
        canvas: Canvas,
        ctx: RenderContext,
        index: Int,
        age: Int,
        visible: Int
    ) {
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        val depth = if (visible <= 1) 0f else age / (visible - 1).toFloat()

        val baseY = RenderMath.lerp(height * 0.78f, height * 0.58f, depth)
        val peakScale = RenderMath.lerp(1f, 0.55f, depth) *
            (0.55f + ctx.sensitivity * 0.8f) *
            (1f + beatBoost * 0.18f)
        val alpha = RenderMath.lerp(
            0.26f + ctx.density * 0.22f,
            0.035f,
            depth
        )
        val amplitude = height * 0.30f * peakScale

        ridgePath.reset()
        fillPath.reset()

        var prevX = 0f
        var prevY = baseY - history[index * bins] * amplitude
        ridgePath.moveTo(prevX, prevY)
        // 填充路径从底部起笔，形成“山体”而不是悬空的线。
        fillPath.moveTo(0f, height)
        fillPath.lineTo(prevX, prevY)

        for (i in 1 until bins) {
            val x = width * i / (bins - 1).toFloat()
            val y = baseY - history[index * bins + i] * amplitude
            // 用中点二次贝塞尔平滑 64 个频段之间的折角。
            val midX = (prevX + x) * 0.5f
            val midY = (prevY + y) * 0.5f
            ridgePath.quadTo(prevX, prevY, midX, midY)
            fillPath.quadTo(prevX, prevY, midX, midY)
            prevX = x
            prevY = y
        }
        ridgePath.lineTo(prevX, prevY)
        fillPath.lineTo(prevX, prevY)
        fillPath.lineTo(width, height)
        fillPath.close()

        fillPaint.color = RenderMath.withAlpha(
            if (depth < 0.45f) ctx.palette.accent else ctx.palette.glow,
            alpha * (0.45f + ctx.glow * 0.55f)
        )
        canvas.drawPath(fillPath, fillPaint)

        // 只有最前面的几层需要描边和光晕：远处层数多，但贡献的细节很少。
        if (depth < 0.24f) {
            glowPaint.strokeWidth = 6f + ctx.glow * 12f
            glowPaint.color = RenderMath.withAlpha(
                ctx.palette.accent,
                0.10f + ctx.glow * 0.12f
            )
            canvas.drawPath(ridgePath, glowPaint)

            linePaint.strokeWidth = 1.4f + ctx.lineWidth * 3.2f
            linePaint.color = RenderMath.withAlpha(
                if (age == 0) ctx.palette.line else ctx.palette.accent,
                if (age == 0) 0.95f else 0.55f
            )
            canvas.drawPath(ridgePath, linePaint)
        }
    }

    override fun reset() {
        history.fill(0f)
        smoothed.fill(0f)
        writeIndex = 0
        filled = 0
        pushAccumulator = 1f
        beatBoost = 0f
        lastBeatSequence = 0L
        ridgePath.reset()
        fillPath.reset()
    }

    private companion object {
        const val MAX_HISTORY = 64
        const val PUSH_INTERVAL_SEC = 0.036f
    }
}
