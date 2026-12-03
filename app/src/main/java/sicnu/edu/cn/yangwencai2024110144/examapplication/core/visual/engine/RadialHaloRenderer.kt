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

    /**
     * 绘制一帧环形声纹。
     *
     * 步骤：
     * 1. 平滑电平；节拍到来时在固定数组中占一个“扩散环”槽位；
     * 2. 非减少动效时推进整体旋转与扩散环年龄；
     * 3. 画多层低透明度底色圆，制造中心能量核的辉光；
     * 4. 画三圈极坐标声纹：频谱沿圆周映射，第二圈反向旋转，第三圈额外混入波形；
     * 5. 画中心核与尚未消散的节拍扩散环。
     */
    override fun draw(canvas: Canvas, ctx: RenderContext) {
        if (ctx.width <= 0 || ctx.height <= 0) return
        val width = ctx.width.toFloat()
        val height = ctx.height.toFloat()
        val dt = ctx.dtSec

        level = RenderMath.approach(level, ctx.frame.level, 0.25f, dt)

        // 节拍扩散环：最多同时存在 PULSE_COUNT 个，新节拍复用最老的槽位。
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

        // 背景辉光：层数随画质，越外层越淡。
        for (pass in 0 until ctx.quality.glowPasses) {
            fillPaint.color = RenderMath.withAlpha(
                ctx.palette.glow,
                (0.045f + level * 0.05f) / (pass + 1)
            )
            canvas.drawCircle(cx, cy, base * (1.5f + pass * 0.65f), fillPaint)
        }

        // 性能档减少圆周采样点，其余档位 96 段足以看起来圆滑。
        val segments = if (ctx.quality.tier == QualityTier.PERFORMANCE) 64 else 96
        val bins = ctx.frame.spectrum.size
        val waves = ctx.frame.waveform.size
        if (bins == 0 || waves == 0) return

        for (ring in 0 until 3) {
            ringPath.reset()
            // 第二圈反向旋转，三圈之间形成轻微的“对切”动态。
            val direction = if (ring == 1) -1f else 1f
            val ringBase = base * (1f + ring * 0.22f)
            for (seg in 0..segments) {
                val angle = seg / segments.toFloat() * TWO_PI +
                    rotation * direction * (1f + ring * 0.2f)
                // 把圆周等分成 64 个频段；第三圈再叠加 256 点波形。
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
            // 每圈先画一层粗光晕，再画细主线；外层圈稍细稍淡。
            glowPaint.strokeWidth = 5f + ctx.glow * 12f * (1f - ring * 0.2f)
            glowPaint.color = RenderMath.withAlpha(color, 0.10f + ctx.glow * 0.12f)
            canvas.drawPath(ringPath, glowPaint)

            strokePaint.strokeWidth = (1.1f + ctx.lineWidth * 4f) * (1.15f - ring * 0.15f)
            strokePaint.color = RenderMath.withAlpha(color, 0.90f - ring * 0.20f)
            canvas.drawPath(ringPath, strokePaint)
        }

        // 中心能量核：随电平轻微变大、变亮。
        fillPaint.color = RenderMath.withAlpha(
            ctx.palette.line,
            0.50f + level * 0.40f
        )
        canvas.drawCircle(cx, cy, base * 0.05f + level * base * 0.05f, fillPaint)

        // 扩散环：age 从 0 到 1，半径扩大、描边变细、透明度衰减到 0。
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
