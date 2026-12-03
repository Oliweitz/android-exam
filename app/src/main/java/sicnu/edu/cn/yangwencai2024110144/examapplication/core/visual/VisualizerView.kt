package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.annotation.RequiresApi
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AudioFrame
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderTelemetry
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.AuraShader
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.BackgroundPainter
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.BreathingLineRenderer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.ParticleNebulaRenderer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.RadialHaloRenderer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.RenderContext
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.ShaderAura
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.SpectrumRidgeRenderer
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual.engine.VisualRenderer
import kotlin.math.abs
import kotlin.math.max

/**
 * 实时可视化画布：音频帧 → 分层渲染 → 呼吸的动态画布。
 *
 * 对外语义与团队契约 6.2 / 7.2 对齐：
 * [submitFrame] / [setParams] / [setPreset] / [setQuality] / [setReducedMotion] /
 * [capture] / [capturePoster] / [telemetry] / [release]。
 *
 * 关键实现：
 * - 四画风独立 [VisualRenderer] 策略，切换时 320ms 交叉淡入；
 * - 6 个参数与配色都做 300ms 级缓动，预设 morphing 不闪屏；
 * - 自适应画质由 [QualityController] 依据 p95 帧耗时升降档并带滞回；
 * - 稳态 onDraw 复用 Paint/Path/数组，不产生逐帧对象；
 * - API 33+ AGSL 光晕，低版本/编译失败自动回退 Canvas；
 * - 截图与 2K 海报离屏渲染，使用同一套 Renderer 保证与屏幕一致。
 */
class VisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** 手势 API：由页面接入参数系统，画布本身不持有业务状态。 */
    interface GestureListener {
        fun onStyleStep(direction: Int) {}
        fun onPaletteStep(direction: Int) {}
        fun onFreezeChanged(frozen: Boolean) {}
        fun onResetRequested() {}
    }

    private val backgroundPainter = BackgroundPainter()
    private val auraShader: AuraShader? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) createAuraShader() else null

    private val renderers: Array<VisualRenderer> = arrayOf(
        BreathingLineRenderer(),
        SpectrumRidgeRenderer(),
        ParticleNebulaRenderer(),
        RadialHaloRenderer()
    )

    private val renderContext = RenderContext()
    private val qualityController = QualityController()
    private val easedParams = EasedVisualParams(VisualParams())

    private var targetParams = VisualParams()
    private var qualitySetting = RenderQuality.AUTO
    private var reducedMotion = false
    private var frozen = false
    private var gestureListener: GestureListener? = null

    private var activeStyle = VisualStyle.BREATHING_LINE
    private var previousStyle: VisualStyle? = null
    private var styleTransitionStartNanos = 0L

    private var paletteFrom: VisualPalette = VisualPalettes.AURORA
    private var paletteTo: VisualPalette = VisualPalettes.AURORA
    private var paletteTransitionStartNanos = 0L
    private var paletteTransitioning = false

    private var phaseSec = 0f
    private var lastDrawNanos = 0L

    private var fps = 0f
    private var fpsFrames = 0
    private var fpsWindowStartMs = 0L
    private var droppedFrames = 0L
    private var lastProfile: QualityProfile = QualityProfile.BALANCED

    private var offscreenBitmap: Bitmap? = null
    private var offscreenCanvas: Canvas? = null
    private val offscreenPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private var longPressActive = false
    private var downX = 0f
    private var downY = 0f
    private var windowVisible = true

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                gestureListener?.onResetRequested()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (frozen) return
                frozen = true
                longPressActive = true
                lastDrawNanos = 0L
                gestureListener?.onFreezeChanged(true)
                invalidate()
            }
        }
    )

    init {
        isFocusable = false
    }

    // ---------------------------------------------------------------------
    // 对外契约
    // ---------------------------------------------------------------------

    /**
     * 提交一帧音频。[frame] 为 null 表示音源停止，画面会平滑衰减到静止态。
     * 约定：不修改传入数组，只拷贝到内部固定缓冲。
     */
    fun submitFrame(frame: AudioFrame?) {
        renderContext.frame.submit(frame, SystemClock.elapsedRealtime())
        if (frozen) return
        if (reducedMotion) {
            invalidate()
        } else {
            postInvalidateOnAnimation()
        }
    }

    fun setParams(newParams: VisualParams) {
        val clamped = newParams.clamped()
        val old = targetParams

        if (clamped.style != old.style) {
            previousStyle = activeStyle
            activeStyle = clamped.style
            styleTransitionStartNanos = System.nanoTime()
        }
        if (clamped.palette != old.palette) {
            paletteFrom = currentPaletteSnapshot()
            paletteTo = VisualPalettes.of(clamped.palette)
            paletteTransitioning = true
            paletteTransitionStartNanos = System.nanoTime()
        }
        targetParams = clamped
        if (reducedMotion) {
            easedParams.snapTo(clamped)
            previousStyle = null
            paletteTransitioning = false
        }
        invalidate()
    }

    fun setPreset(preset: VisualPreset) {
        setParams(preset.params)
    }

    fun setQuality(quality: RenderQuality) {
        if (qualitySetting == quality) return
        qualitySetting = quality
        qualityController.setSetting(quality)
        invalidate()
    }

    fun setReducedMotion(enabled: Boolean) {
        if (reducedMotion == enabled) return
        reducedMotion = enabled
        if (enabled) {
            easedParams.snapTo(targetParams)
            previousStyle = null
            paletteTransitioning = false
            applyPaletteToContext()
            lastDrawNanos = 0L
            invalidate()
        } else {
            lastDrawNanos = 0L
            postInvalidateOnAnimation()
        }
    }

    /**
     * 把当前画布稳定渲染为 Bitmap。与屏幕视觉一致，但按目标分辨率重新渲染，
     * 不放大截图，因此海报级尺寸也保持清晰。
     */
    fun capture(width: Int = this.width, height: Int = this.height): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val bitmap = try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        } catch (error: Throwable) {
            return null
        }
        val canvas = Canvas(bitmap)
        val painter = BackgroundPainter()
        renderScene(
            canvas = canvas,
            targetWidth = width,
            targetHeight = height,
            painter = painter,
            allowStyleTransition = false,
            finishTransitions = false,
            dtSec = 0f,
            nowNanos = System.nanoTime()
        )
        painter.release()
        return bitmap
    }

    /** 离屏合成竖版海报：画布 + 标题/副标题/日期/页脚，不依赖屏幕 UI。 */
    fun capturePoster(
        width: Int = VisualDefaults.POSTER_WIDTH,
        height: Int = VisualDefaults.POSTER_HEIGHT,
        spec: PosterSpec
    ): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val bitmap = capture(width, height) ?: return null
        drawPosterOverlay(Canvas(bitmap), width, height, spec)
        return bitmap
    }

    fun telemetry(): RenderTelemetry = RenderTelemetry(
        fps = fps,
        p95FrameMs = qualityController.p95FrameMs,
        droppedFrames = droppedFrames,
        qualityLevel = qualityController.profile.tier.label
    )

    fun setGestureListener(listener: GestureListener?) {
        gestureListener = listener
        isClickable = listener != null
    }

    /** 页面销毁时显式释放 shader、离屏位图与历史缓冲。 */
    fun release() {
        releaseOffscreen()
        backgroundPainter.release()
        auraShader?.release()
        for (renderer in renderers) renderer.reset()
        renderContext.frame.reset()
    }

    // ---------------------------------------------------------------------
    // 帧循环
    // ---------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val nowNanos = System.nanoTime()
        val rawFrameMs = if (lastDrawNanos == 0L) {
            DEFAULT_FRAME_MS
        } else {
            ((nowNanos - lastDrawNanos) / 1_000_000f).coerceIn(0.1f, 100f)
        }
        lastDrawNanos = nowNanos
        val dtSec = if (frozen) 0f else (rawFrameMs / 1000f).coerceIn(0.001f, 0.05f)

        if (!frozen) advance(dtSec)

        val measured = if (frozen || reducedMotion) DEFAULT_FRAME_MS else rawFrameMs
        val profile = qualityController.onFrame(measured)
        if (profile !== lastProfile) {
            lastProfile = profile
            releaseOffscreen()
        }

        renderContext.dtSec = dtSec
        renderContext.quality = profile

        if (profile.renderScale < 0.98f) {
            drawScaled(canvas, profile.renderScale, dtSec, nowNanos)
        } else {
            renderScene(
                canvas = canvas,
                targetWidth = width,
                targetHeight = height,
                painter = backgroundPainter,
                allowStyleTransition = true,
                finishTransitions = true,
                dtSec = dtSec,
                nowNanos = nowNanos
            )
        }

        updateFrameMetrics(rawFrameMs)
        scheduleNextFrame()
    }

    private fun advance(dtSec: Float) {
        if (reducedMotion) {
            easedParams.snapTo(targetParams)
        } else {
            easedParams.approachTo(targetParams, dtSec)
            phaseSec += dtSec * (0.35f + easedParams.motion * 0.85f)
        }
        renderContext.frame.advance(
            dtSec = dtSec,
            nowMs = SystemClock.elapsedRealtime(),
            smoothing = easedParams.smoothing,
            sensitivity = easedParams.sensitivity,
            reducedMotion = reducedMotion
        )
    }

    private fun drawScaled(canvas: Canvas, scale: Float, dtSec: Float, nowNanos: Long) {
        val targetWidth = max(1, (width * scale).toInt())
        val targetHeight = max(1, (height * scale).toInt())
        val bitmap = ensureOffscreen(targetWidth, targetHeight)
        val offscreen = offscreenCanvas
        if (bitmap == null || offscreen == null) {
            renderScene(
                canvas = canvas,
                targetWidth = width,
                targetHeight = height,
                painter = backgroundPainter,
                allowStyleTransition = true,
                finishTransitions = true,
                dtSec = dtSec,
                nowNanos = nowNanos
            )
            return
        }
        renderScene(
            canvas = offscreen,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            painter = backgroundPainter,
            allowStyleTransition = true,
            finishTransitions = true,
            dtSec = dtSec,
            nowNanos = nowNanos
        )
        canvas.save()
        canvas.scale(
            width.toFloat() / targetWidth,
            height.toFloat() / targetHeight
        )
        canvas.drawBitmap(bitmap, 0f, 0f, offscreenPaint)
        canvas.restore()
    }

    private fun renderScene(
        canvas: Canvas,
        targetWidth: Int,
        targetHeight: Int,
        painter: BackgroundPainter,
        allowStyleTransition: Boolean,
        finishTransitions: Boolean,
        dtSec: Float,
        nowNanos: Long
    ) {
        if (targetWidth <= 0 || targetHeight <= 0) return

        renderContext.width = targetWidth
        renderContext.height = targetHeight
        renderContext.timeSec = phaseSec
        renderContext.dtSec = dtSec
        renderContext.reducedMotion = reducedMotion
        renderContext.sensitivity = easedParams.sensitivity
        renderContext.smoothing = easedParams.smoothing
        renderContext.density = easedParams.density
        renderContext.glow = easedParams.glow
        renderContext.lineWidth = easedParams.lineWidth
        renderContext.motion = easedParams.motion
        renderContext.quality = qualityController.profile

        resolvePalette(nowNanos, finishTransitions)
        painter.draw(canvas, renderContext, auraShader)

        val previous = if (allowStyleTransition && !reducedMotion) previousStyle else null
        if (previous != null) {
            val raw = ((nowNanos - styleTransitionStartNanos) / 1_000_000_000f /
                VisualDefaults.STYLE_MORPH_SEC).coerceIn(0f, 1f)
            if (raw < 1f) {
                val alpha =
                    (255f * (1f - RenderMath.easeInOutCubic(raw))).toInt().coerceIn(0, 255)
                val layer = canvas.saveLayerAlpha(
                    0f,
                    0f,
                    targetWidth.toFloat(),
                    targetHeight.toFloat(),
                    alpha
                )
                renderers[previous.ordinal].draw(canvas, renderContext)
                canvas.restoreToCount(layer)
            } else {
                previousStyle = null
            }
        }

        // 新画风始终全量绘制，旧画风以淡出层垫在下面。
        renderers[activeStyle.ordinal].draw(canvas, renderContext)
    }

    private fun resolvePalette(nowNanos: Long, finishTransitions: Boolean) {
        if (paletteTransitioning && !reducedMotion) {
            val raw = ((nowNanos - paletteTransitionStartNanos) / 1_000_000_000f /
                VisualDefaults.PALETTE_MORPH_SEC).coerceIn(0f, 1f)
            renderContext.palette.blend(
                paletteFrom,
                paletteTo,
                RenderMath.easeInOutCubic(raw)
            )
            if (finishTransitions && raw >= 1f) {
                paletteTransitioning = false
                renderContext.palette.set(paletteTo)
            }
        } else {
            renderContext.palette.set(paletteTo)
        }
    }

    private fun currentPaletteSnapshot(): VisualPalette {
        if (!paletteTransitioning || reducedMotion) return paletteTo
        val raw = ((System.nanoTime() - paletteTransitionStartNanos) / 1_000_000_000f /
            VisualDefaults.PALETTE_MORPH_SEC).coerceIn(0f, 1f)
        val t = RenderMath.easeInOutCubic(raw)
        return VisualPalette(
            id = paletteTo.id,
            backgroundTop = RenderMath.lerpArgb(
                paletteFrom.backgroundTop,
                paletteTo.backgroundTop,
                t
            ),
            backgroundBottom = RenderMath.lerpArgb(
                paletteFrom.backgroundBottom,
                paletteTo.backgroundBottom,
                t
            ),
            line = RenderMath.lerpArgb(paletteFrom.line, paletteTo.line, t),
            accent = RenderMath.lerpArgb(paletteFrom.accent, paletteTo.accent, t),
            glow = RenderMath.lerpArgb(paletteFrom.glow, paletteTo.glow, t)
        )
    }

    private fun applyPaletteToContext() {
        renderContext.palette.set(paletteTo)
    }

    private fun scheduleNextFrame() {
        if (frozen || reducedMotion) return
        if (!isAttachedToWindow || !isShown || !windowVisible) return
        postInvalidateOnAnimation()
    }

    private fun updateFrameMetrics(frameMs: Float) {
        fpsFrames++
        val now = SystemClock.elapsedRealtime()
        if (fpsWindowStartMs == 0L) fpsWindowStartMs = now
        val elapsed = now - fpsWindowStartMs
        if (elapsed >= 500L) {
            fps = fpsFrames * 1000f / elapsed
            fpsFrames = 0
            fpsWindowStartMs = now
        }
        if (!frozen && frameMs > 20f) droppedFrames++
    }

    // ---------------------------------------------------------------------
    // 离屏缓冲
    // ---------------------------------------------------------------------

    private fun ensureOffscreen(targetWidth: Int, targetHeight: Int): Bitmap? {
        val current = offscreenBitmap
        if (current != null &&
            offscreenCanvas != null &&
            current.width == targetWidth &&
            current.height == targetHeight
        ) {
            return current
        }
        releaseOffscreen()
        return try {
            val bitmap = Bitmap.createBitmap(
                targetWidth,
                targetHeight,
                Bitmap.Config.ARGB_8888
            )
            offscreenBitmap = bitmap
            offscreenCanvas = Canvas(bitmap)
            bitmap
        } catch (error: Throwable) {
            null
        }
    }

    private fun releaseOffscreen() {
        offscreenCanvas = null
        offscreenBitmap?.recycle()
        offscreenBitmap = null
    }

    // ---------------------------------------------------------------------
    // 海报排版
    // ---------------------------------------------------------------------

    private fun drawPosterOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        spec: PosterSpec
    ) {
        val w = width.toFloat()
        val h = height.toFloat()
        val margin = w * 0.08f
        val maxWidth = w - margin * 2f
        val accent = renderContext.palette.accent

        val scrim = Paint(Paint.ANTI_ALIAS_FLAG)
        scrim.shader = LinearGradient(
            0f,
            h * 0.50f,
            0f,
            h,
            intArrayOf(0x00000000, 0xB3000000.toInt(), 0xE6000000.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.50f, w, h, scrim)
        scrim.shader = null

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = h * 0.050f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.02f
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            textSize = h * 0.022f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = h * 0.017f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.12f
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99FFFFFF.toInt()
            textSize = h * 0.015f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            letterSpacing = 0.06f
        }
        val brandPaint = TextPaint(footerPaint).apply {
            textAlign = Paint.Align.RIGHT
            color = RenderMath.withAlpha(accent, 0.92f)
            letterSpacing = 0.18f
        }
        val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = h * 0.0012f
            color = RenderMath.withAlpha(accent, 0.45f)
        }

        var baseline = h * 0.795f
        canvas.drawText(
            ellipsize(spec.title, titlePaint, maxWidth),
            margin,
            baseline,
            titlePaint
        )
        baseline += h * 0.042f
        canvas.drawText(
            ellipsize(spec.subtitle, subtitlePaint, maxWidth),
            margin,
            baseline,
            subtitlePaint
        )
        baseline += h * 0.032f
        canvas.drawText(
            ellipsize(spec.meta, metaPaint, maxWidth),
            margin,
            baseline,
            metaPaint
        )

        canvas.drawLine(margin, h * 0.912f, w - margin, h * 0.912f, hairline)
        canvas.drawText(spec.footer, margin, h * 0.950f, footerPaint)
        canvas.drawText("ECHOCANVAS", w - margin, h * 0.950f, brandPaint)
    }

    private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String =
        TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()

    // ---------------------------------------------------------------------
    // 生命周期 / 手势
    // ---------------------------------------------------------------------

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastDrawNanos = 0L
        if (isShown) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        lastDrawNanos = 0L
        releaseOffscreen()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        lastDrawNanos = 0L
        if (visibility == VISIBLE) postInvalidateOnAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == VISIBLE
        lastDrawNanos = 0L
        if (windowVisible) postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        lastDrawNanos = 0L
        releaseOffscreen()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val listener = gestureListener ?: return super.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                longPressActive = false
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (longPressActive) {
                    endLongPress(listener)
                } else {
                    handleSwipe(event, listener)
                }
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (longPressActive) endLongPress(listener)
                return true
            }
        }
        return true
    }

    private fun handleSwipe(event: MotionEvent, listener: GestureListener) {
        val dx = event.x - downX
        val dy = event.y - downY
        val threshold = SWIPE_THRESHOLD_DP * resources.displayMetrics.density
        if (abs(dx) > threshold && abs(dx) > abs(dy) * 1.3f) {
            listener.onStyleStep(if (dx < 0f) 1 else -1)
        } else if (abs(dy) > threshold && abs(dy) > abs(dx) * 1.3f) {
            listener.onPaletteStep(if (dy < 0f) 1 else -1)
        }
    }

    private fun endLongPress(listener: GestureListener) {
        longPressActive = false
        frozen = false
        lastDrawNanos = 0L
        listener.onFreezeChanged(false)
        postInvalidateOnAnimation()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun createAuraShader(): AuraShader = ShaderAura()

    private companion object {
        const val DEFAULT_FRAME_MS = 16.6f
        const val SWIPE_THRESHOLD_DP = 48f
    }
}
