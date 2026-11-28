package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.stage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderTelemetry
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import kotlin.math.PI
import kotlin.math.sin

/**
 * 声场画布占位实现（D 为联调提供）。
 *
 * 正式版由杨文才（B）用分层 Renderer + AGSL/RuntimeShader 替换，
 * 对外语义与第 6.2 节契约保持一致：submitFrame / setParams / capture / telemetry。
 * 契约：不修改传入帧数组；稳态绘制复用 Paint/Path/数组，避免每帧分配。
 */
class StageCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val backgroundPaint = Paint()
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val path = Path()

    private var waveform = FloatArray(AudioFrame.WAVEFORM_SIZE)
    private var spectrum = FloatArray(AudioFrame.SPECTRUM_SIZE)

    private var params = VisualParams()
    private var reducedMotion = false

    private var targetLevel = 0f
    private var level = 0f
    private var phase = 0f

    private var fps = 0f
    private var frameCount = 0
    private var windowStartMs = 0L
    private var droppedFrames = 0L
    private var lastDrawNanos = 0L
    private var p95FrameMs = 0f
    private val frameSamples = FloatArray(FRAME_SAMPLES)

    private var shaderWidth = 0
    private var shaderHeight = 0
    private var shaderPalette = -1
    private var haloShader: Shader? = null

    init {
        backgroundPaint.style = Paint.Style.FILL
        isFocusable = false
        contentDescription = context.getString(
            sicnu.edu.cn.yangwencai2024110144.examapplication.R.string.stage_canvas_desc
        )
    }

    fun submitFrame(frame: AudioFrame?) {
        if (frame != null) {
            if (frame.waveform.size == waveform.size) {
                System.arraycopy(frame.waveform, 0, waveform, 0, waveform.size)
            } else {
                waveform = frame.waveform.copyOf()
            }
            if (frame.spectrum.size == spectrum.size) {
                System.arraycopy(frame.spectrum, 0, spectrum, 0, spectrum.size)
            } else {
                spectrum = frame.spectrum.copyOf()
            }
            targetLevel = frame.level.coerceIn(0f, 1f)
        } else {
            targetLevel = 0f
        }
        invalidate()
    }

    fun setParams(newParams: VisualParams) {
        params = newParams.clamped()
        invalidate()
    }

    fun setReducedMotion(enabled: Boolean) {
        reducedMotion = enabled
        invalidate()
    }

    fun setQuality(quality: RenderQuality) {
        // 占位实现不区分画质，正式 Renderer 会按档位调整采样与光效。
    }

    fun capture(width: Int = this.width, height: Int = this.height): Bitmap? {
        if (width <= 0 || height <= 0 || this.width <= 0 || this.height <= 0) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (width == this.width && height == this.height) {
            draw(canvas)
        } else {
            canvas.scale(width / this.width.toFloat(), height / this.height.toFloat())
            draw(canvas)
        }
        return bitmap
    }

    fun telemetry(): RenderTelemetry = RenderTelemetry(
        fps = fps,
        p95FrameMs = p95FrameMs,
        droppedFrames = droppedFrames,
        qualityLevel = RenderQuality.AUTO.label
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        if (lastDrawNanos != 0L) {
            val frameMs = (now - lastDrawNanos) / 1_000_000f
            frameSamples[frameCount % FRAME_SAMPLES] = frameMs
            if (frameMs > 16.7f) droppedFrames++
        }
        lastDrawNanos = now

        val palette = PALETTES.getValue(params.palette)
        drawBackground(canvas, palette)

        val smoothing = 0.10f + (1f - params.smoothing) * 0.5f
        level += (targetLevel - level) * if (reducedMotion) 1f else smoothing
        if (!reducedMotion) phase += 0.045f

        when (params.style) {
            VisualStyle.BREATHING_LINE -> drawBreathingLine(canvas, palette)
            VisualStyle.SPECTRUM_RIDGE -> drawSpectrumRidge(canvas, palette)
            VisualStyle.PARTICLE_NEBULA -> drawParticleNebula(canvas, palette)
            VisualStyle.RADIAL_HALO -> drawRadialHalo(canvas, palette)
        }

        updateFpsCounters()
        if (!reducedMotion) postInvalidateOnAnimation()
    }

    private fun drawBackground(canvas: Canvas, palette: Palette) {
        if (backgroundPaint.shader == null ||
            shaderWidth != width ||
            shaderHeight != height ||
            shaderPalette != params.palette.ordinal
        ) {
            backgroundPaint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                palette.backgroundTop, palette.backgroundBottom,
                Shader.TileMode.CLAMP
            )
            haloShader = RadialGradient(
                width * 0.5f, height * 0.42f, height * 0.5f,
                intArrayOf(palette.halo, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            shaderWidth = width
            shaderHeight = height
            shaderPalette = params.palette.ordinal
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)

        fillPaint.shader = haloShader
        fillPaint.alpha = (40 + params.glow * 90).toInt()
        canvas.drawCircle(width * 0.5f, height * 0.42f, height * 0.5f, fillPaint)
        fillPaint.shader = null
        fillPaint.alpha = 255
    }

    private fun drawBreathingLine(canvas: Canvas, palette: Palette) {
        path.reset()
        val centerY = height * 0.52f
        val amplitude = height * 0.16f * (0.3f + level)
        val n = waveform.size
        for (i in 0 until n step 2) {
            val x = width * i / (n - 1).toFloat()
            val breathe = if (reducedMotion) 0f else sin(phase + i * 0.012f) * height * 0.012f
            val y = centerY + waveform[i] * amplitude + breathe
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        strokeWithGlow(canvas, palette, 1f + params.lineWidth * 6f, 4f + params.glow * 30f)
    }

    private fun drawSpectrumRidge(canvas: Canvas, palette: Palette) {
        path.reset()
        val n = spectrum.size
        val baseY = height * 0.72f
        path.moveTo(0f, height.toFloat())
        path.lineTo(0f, baseY)
        for (i in 0 until n) {
            val x = width * i / (n - 1).toFloat()
            val h = spectrum[i] * height * 0.34f * (0.4f + level)
            val y = baseY - h - sin(phase + i * 0.2f).toFloat() * 3f
            path.lineTo(x, y)
        }
        path.lineTo(width.toFloat(), baseY)
        path.lineTo(width.toFloat(), height.toFloat())
        path.close()

        fillPaint.shader = LinearGradient(
            0f, baseY - height * 0.35f, 0f, baseY,
            palette.accent, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        fillPaint.alpha = 220
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null
        fillPaint.alpha = 255
        strokeWithGlow(canvas, palette, 1f + params.lineWidth * 4f, 2f + params.glow * 18f)
    }

    private fun drawParticleNebula(canvas: Canvas, palette: Palette) {
        val count = (60 + params.density * 140).toInt()
        for (i in 0 until count) {
            val seed = i * 0.618f
            val x = ((seed * 7.13f + phase * 0.12f) % 1f) * width
            val y = ((seed * 13.37f + phase * 0.08f) % 1f) * height
            val radius = 1.2f + (i % 5) * (0.6f + level * 1.6f) * (0.5f + params.glow)
            dotPaint.color = if (i % 3 == 0) palette.accent else palette.line
            dotPaint.alpha = (60 + level * 160).toInt().coerceIn(40, 220)
            canvas.drawCircle(x, y, radius, dotPaint)
        }
        path.reset()
        path.moveTo(0f, height * 0.5f)
        for (i in 0 until waveform.size step 4) {
            val x = width * i / (waveform.size - 1).toFloat()
            val y = height * 0.5f + waveform[i] * height * 0.2f * (0.3f + level)
            path.lineTo(x, y)
        }
        strokeWithGlow(canvas, palette, 1f + params.lineWidth * 3f, 3f + params.glow * 20f)
    }

    private fun drawRadialHalo(canvas: Canvas, palette: Palette) {
        val cx = width * 0.5f
        val cy = height * 0.46f
        val baseRadius = minOf(width, height) * 0.22f
        linePaint.strokeWidth = 1f + params.lineWidth * 4f
        for (ring in 0 until 3) {
            path.reset()
            val segments = 96
            for (i in 0..segments) {
                val angle = (i / segments.toFloat()) * 2f * PI.toFloat() + phase * 0.3f
                val bin = spectrum[(i * spectrum.size / segments) % spectrum.size]
                val radius = baseRadius * (1f + ring * 0.16f) +
                    bin * height * 0.07f * (0.3f + level) * (1f + ring * 0.2f)
                val x = cx + kotlin.math.cos(angle) * radius
                val y = cy + kotlin.math.sin(angle) * radius
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            linePaint.color = if (ring == 1) palette.accent else palette.line
            linePaint.alpha = 220 - ring * 50
            canvas.drawPath(path, linePaint)
        }
        linePaint.alpha = 255
    }

    private fun strokeWithGlow(canvas: Canvas, palette: Palette, strokeWidth: Float, glowRadius: Float) {
        linePaint.strokeWidth = strokeWidth
        linePaint.color = palette.line
        linePaint.alpha = 70
        canvas.drawPath(path, linePaint)
        linePaint.strokeWidth = strokeWidth * 1.8f
        linePaint.alpha = 45
        canvas.drawPath(path, linePaint)
        linePaint.strokeWidth = strokeWidth
        linePaint.alpha = 255
        canvas.drawPath(path, linePaint)

        if (params.glow > 0.05f) {
            glowPaint.strokeWidth = strokeWidth * (1.4f + params.glow)
            glowPaint.color = palette.accent
            glowPaint.alpha = (params.glow * 110).toInt()
            canvas.drawPath(path, glowPaint)
        }
    }

    private fun updateFpsCounters() {
        val nowMs = System.currentTimeMillis()
        frameCount++
        if (windowStartMs == 0L) windowStartMs = nowMs
        if (nowMs - windowStartMs >= 500L) {
            fps = frameCount * 1000f / (nowMs - windowStartMs)
            frameCount = 0
            windowStartMs = nowMs

            val copy = frameSamples.copyOf()
            copy.sort()
            p95FrameMs = copy[(copy.size * 0.95f).toInt().coerceIn(0, copy.lastIndex)]
        }
    }

    private data class Palette(
        val backgroundTop: Int,
        val backgroundBottom: Int,
        val line: Int,
        val accent: Int,
        val halo: Int
    )

    private companion object {
        const val FRAME_SAMPLES = 120

        val PALETTES: Map<PaletteId, Palette> = mapOf(
            PaletteId.AURORA to Palette(
                0xFF060A10.toInt(), 0xFF0B1E2A.toInt(),
                0xFF9BF6E7.toInt(), 0xFF38E1C8.toInt(), 0x667A6BFF
            ),
            PaletteId.EMBER to Palette(
                0xFF0E0705.toInt(), 0xFF2A0F08.toInt(),
                0xFFFFC27A.toInt(), 0xFFFF7A45.toInt(), 0x66FF4D2E
            ),
            PaletteId.OCEAN to Palette(
                0xFF03090F.toInt(), 0xFF062B3A.toInt(),
                0xFF9FD9FF.toInt(), 0xFF3FA9F5.toInt(), 0x6638E1C8
            ),
            PaletteId.MONO to Palette(
                0xFF08090A.toInt(), 0xFF1B1E21.toInt(),
                0xFFF2F4F6.toInt(), 0xFFB9C2CA.toInt(), 0x44FFFFFF
            ),
            PaletteId.NEON to Palette(
                0xFF0B0710.toInt(), 0xFF24103F.toInt(),
                0xFFFF9CCB.toInt(), 0xFFFF4FA3.toInt(), 0x667A6BFF
            )
        )
    }
}
