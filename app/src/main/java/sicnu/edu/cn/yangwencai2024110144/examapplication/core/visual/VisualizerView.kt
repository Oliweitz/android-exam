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

    /**
     * 手势 API：由页面接入参数系统，画布本身不持有业务状态。
     * 画布只识别“意图”（换画风/换配色/冻结/重置），真正的参数变更由 ViewModel 决定。
     */
    interface GestureListener {
        /** 左右滑动：direction = +1 下一个画风，-1 上一个画风。 */
        fun onStyleStep(direction: Int) {}

        /** 上下滑动：direction = +1 下一套配色，-1 上一套配色。 */
        fun onPaletteStep(direction: Int) {}

        /** 长按开始/结束冻结。 */
        fun onFreezeChanged(frozen: Boolean) {}

        /** 双击回到默认参数。 */
        fun onResetRequested() {}
    }

    /** 共享背景层（渐变 + 暗角 + 光晕）。 */
    private val backgroundPainter = BackgroundPainter()

    /** API 33+ 才有 AGSL；低版本保持 null，由 BackgroundPainter 走 Canvas 回退。 */
    private val auraShader: AuraShader? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) createAuraShader() else null

    /** 四种画风策略，下标与 VisualStyle.ordinal 对齐，切换时按 ordinal 取渲染器。 */
    private val renderers: Array<VisualRenderer> = arrayOf(
        BreathingLineRenderer(),
        SpectrumRidgeRenderer(),
        ParticleNebulaRenderer(),
        RadialHaloRenderer()
    )

    /** 每帧原地更新的共享上下文：尺寸/时间/音频快照/配色/画质。 */
    private val renderContext = RenderContext()

    /** p95 帧耗时反馈的自适应画质控制器。 */
    private val qualityController = QualityController()

    /** 参数的“当前值”，逐帧逼近 targetParams，实现 morphing。 */
    private val easedParams = EasedVisualParams(VisualParams())

    /** 参数的“目标值”，由 setParams/setPreset 写入。 */
    private var targetParams = VisualParams()
    private var qualitySetting = RenderQuality.AUTO
    private var reducedMotion = false

    /** 长按冻结：冻结时 dt=0，相位/音频平滑/粒子全部停住，但保留最后一帧形态。 */
    private var frozen = false
    private var gestureListener: GestureListener? = null

    // ---- 画风过渡：旧渲染器 320ms 淡出，新渲染器全量绘制 ----
    private var activeStyle = VisualStyle.BREATHING_LINE
    private var previousStyle: VisualStyle? = null
    private var styleTransitionStartNanos = 0L

    // ---- 配色过渡：300ms 逐通道插值；from 是切换瞬间的快照 ----
    private var paletteFrom: VisualPalette = VisualPalettes.AURORA
    private var paletteTo: VisualPalette = VisualPalettes.AURORA
    private var paletteTransitionStartNanos = 0L
    private var paletteTransitioning = false

    /** 累计动画时间（秒）；只受 motion 影响，与屏幕真实时间解耦。 */
    private var phaseSec = 0f
    private var lastDrawNanos = 0L

    // ---- 遥测：500ms 窗口 FPS、掉帧计数、当前画质档位 ----
    private var fps = 0f
    private var fpsFrames = 0
    private var fpsWindowStartMs = 0L
    private var droppedFrames = 0L
    private var lastProfile: QualityProfile = QualityProfile.BALANCED

    // ---- 低画质离屏缓冲：按 renderScale 渲染后放大到屏幕 ----
    private var offscreenBitmap: Bitmap? = null
    private var offscreenCanvas: Canvas? = null
    private val offscreenPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    // ---- 手势状态 ----
    private var longPressActive = false
    private var downX = 0f
    private var downY = 0f
    private var windowVisible = true

    /**
     * 系统手势检测器只负责“双击重置”和“长按冻结”；
     * 滑动的方向/阈值由 onTouchEvent 自己判断，以便区分切画风与切配色。
     */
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
                // 冻结后不再预约下一帧，只保留当前画面；抬手时恢复。
                lastDrawNanos = 0L
                gestureListener?.onFreezeChanged(true)
                invalidate()
            }
        }
    )

    init {
        // 画布不参与焦点竞争，避免把页面的无障碍焦点/输入焦点抢过来。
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
        // 帧提交只更新快照；真正的平滑/衰减在下一帧 advance() 里做。
        renderContext.frame.submit(frame, SystemClock.elapsedRealtime())
        if (frozen) return
        if (reducedMotion) {
            // 减少动效时按普通 invalidate 重绘，不跟 vsync 连续刷帧。
            invalidate()
        } else {
            // 与屏幕刷新对齐，避免主线程空转。
            postInvalidateOnAnimation()
        }
    }

    /**
     * 更新目标视觉参数。
     *
     * 这里只做三件事：
     * 1. 夹取坏数据；
     * 2. 如果画风/配色变了，记录过渡起点（画风交叉淡入、配色逐通道插值）；
     * 3. 其余 6 个数值参数交给 EasedVisualParams 逐帧逼近。
     *
     * 页面可以在滑杆拖动时高频调用，不会因此分配对象。
     */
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

    /** 应用一个预设：本质上只是把预设里的参数交给 [setParams]，过渡逻辑完全复用。 */
    fun setPreset(preset: VisualPreset) {
        setParams(preset.params)
    }

    /**
     * 设置画质。AUTO 交给 QualityController 自适应；固定档位则锁定预算。
     * 实际渲染预算变化会在下一帧的 onDraw 中通过 [QualityProfile] 生效。
     */
    fun setQuality(quality: RenderQuality) {
        if (qualitySetting == quality) return
        qualitySetting = quality
        qualityController.setSetting(quality)
        invalidate()
    }

    /**
     * 减少动效模式（无障碍）。
     *
     * 开启时立即把缓动参数对齐到目标、结束正在进行的画风/配色过渡，
     * 并停止自发帧循环（只在 submitFrame/setParams 时重绘），从而减少视觉刺激与功耗。
     */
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
        // 截图用独立的背景 painter，避免污染屏幕侧的 shader 缓存。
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

    /**
     * 导出渲染遥测：500ms 窗口平均 FPS、最近窗口 p95 帧耗时、掉帧计数与当前画质档位。
     * 调试面板/性能报告直接读取这里，不侵入渲染内部。
     */
    fun telemetry(): RenderTelemetry = RenderTelemetry(
        fps = fps,
        p95FrameMs = qualityController.p95FrameMs,
        droppedFrames = droppedFrames,
        qualityLevel = qualityController.profile.tier.label
    )

    /** 接入页面手势；传 null 时画布不消费触摸事件，交给父布局。 */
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

    /**
     * 帧循环入口。
     *
     * 顺序：
     * 1. 计算真实帧间隔 dt（首次绘制/尺寸变化后用 16.6ms 占位）；
     * 2. 推进参数缓动、相位与音频平滑（冻结时跳过）；
     * 3. 把本帧耗时喂给画质控制器，档位变化时丢弃旧离屏缓冲；
     * 4. 按预算选择：低画质先进离屏位图再放大，否则直接整屏渲染；
     * 5. 更新 FPS/掉帧统计，并预约下一帧（不可见/冻结/减少动效时不预约）。
     *
     * 稳态下这里不创建任何对象；离屏位图只在尺寸/档位变化时重建。
     */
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
        // 冻结时 dt=0；卡顿后的超大 dt 会被夹到 50ms，避免画面跳变。
        val dtSec = if (frozen) 0f else (rawFrameMs / 1000f).coerceIn(0.001f, 0.05f)

        if (!frozen) advance(dtSec)

        // 冻结/减少动效时用固定 16.6ms 计入统计，避免“暂停”被误判为帧率很高。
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

    /**
     * 推进“时间相关”的状态：
     * - 6 个参数向目标值缓动；
     * - phaseSec 按 motion 加快/减慢；
     * - 音频快照做电平平滑与静音衰减。
     *
     * 减少动效时不推进相位与缓动，只 snap 到目标参数。
     */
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

    /**
     * 低画质路径：按 [scale] 缩小渲染到离屏位图，再一次性放大绘制到屏幕。
     *
     * 目的是把像素填充成本降到 scale²，代价是轻微模糊；离屏分配失败时
     * 自动退回全分辨率直绘，保证画面不断档。
     */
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

    /**
     * 屏幕与离屏渲染共用的场景绘制。
     *
     * 同一套代码保证“截图/海报与屏幕视觉一致”：
     * 1. 用目标尺寸与当前缓动参数填充 RenderContext；
     * 2. 解析本帧配色（可能处于 morph 中）；
     * 3. 先画共享背景，再画画风过渡的旧层（淡出），最后画当前画风；
     * 4. [finishTransitions] 允许本次绘制结束后把过渡标记置为完成（离屏截图传 false）。
     */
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

    /**
     * 计算本帧实际使用的配色：
     * 过渡中按 easeInOutCubic 插值；[finishTransitions] 为 true 且过渡结束时
     * 落定到目标配色并关闭过渡标记，避免每帧继续做插值运算。
     */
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

    /**
     * 取当前配色快照。切换配色时以它为新的起点，
     * 这样连续快速切换也不会从目标色“跳回去”，过渡始终连续。
     */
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

    /** 跳过过渡，直接把目标配色写入渲染上下文（减少动效/初始化时使用）。 */
    private fun applyPaletteToContext() {
        renderContext.palette.set(paletteTo)
    }

    /**
     * 预约下一帧。以下任一情况不预约，从而在后台/不可见/冻结时停止绘制：
     * - 长按冻结；
     * - 减少动效（只在外部输入时重绘）；
     * - 未附着窗口、页面不可见或窗口不可见。
     */
    private fun scheduleNextFrame() {
        if (frozen || reducedMotion) return
        if (!isAttachedToWindow || !isShown || !windowVisible) return
        postInvalidateOnAnimation()
    }

    /** 统计 FPS（500ms 窗口）与掉帧数（>20ms 记一次）；冻结期间的“慢”不计入掉帧。 */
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

    /**
     * 获取与目标尺寸匹配的离屏位图；尺寸一致就复用，否则回收旧图后重建。
     * 分配失败返回 null，调用方会退回全分辨率直绘。
     */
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

    /** 回收离屏位图；档位/尺寸变化、页面销毁时调用，避免占着大块显存。 */
    private fun releaseOffscreen() {
        offscreenCanvas = null
        offscreenBitmap?.recycle()
        offscreenBitmap = null
    }

    // ---------------------------------------------------------------------
    // 海报排版
    // ---------------------------------------------------------------------

    /**
     * 在海报位图上叠排版层。
     *
     * 布局全部用高度比例计算，因此 1080×1920 以外尺寸也能保持相同构图：
     * - 下半屏加黑色渐变遮罩（保证文字在亮色画面上可读）；
     * - 标题/副标题/元信息从 79.5% 高度开始逐行向下排；
     * - 91.2% 处画分隔线，底部左右分别是说明文字与品牌字。
     *
     * 文本超宽时用 [ellipsize] 截断，绝不溢出安全边距。
     */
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

    /** 按当前字体把文本裁到 [maxWidth] 内，超出部分用省略号。 */
    private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String =
        TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()

    // ---------------------------------------------------------------------
    // 生命周期 / 手势
    // ---------------------------------------------------------------------

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 重置帧间隔，避免把“离开前的最后一帧”当成超长帧。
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

    /** 窗口可见性变化（App 切后台/回前台）时暂停/恢复自发帧循环。 */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == VISIBLE
        lastDrawNanos = 0L
        if (windowVisible) postInvalidateOnAnimation()
    }

    /** 尺寸变化会改变构图与离屏缓冲尺寸，旧缓冲必须丢弃。 */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        lastDrawNanos = 0L
        releaseOffscreen()
    }

    /**
     * 手势分发：
     * - GestureDetector 负责双击重置与长按冻结；
     * - 本方法自行判断“位移是否够大、是否明显偏水平/垂直”，避免把轻微滑动也当成手势；
     * - 长按结束后抬手不再触发滑动。
     */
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

    /**
     * 判断滑动方向：水平位移占优 → 切画风；垂直占优 → 切配色。
     * 要求主轴位移至少是另一轴的 1.3 倍，避免斜滑时两个手势来回触发。
     */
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

    /** 结束长按冻结，恢复帧循环。 */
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

    /** 只有 API 33+ 才会走到这里；低版本返回 null，不加载 RuntimeShader。 */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun createAuraShader(): AuraShader = ShaderAura()

    private companion object {
        /** 首帧/冻结后重新起帧时使用的占位帧间隔。 */
        const val DEFAULT_FRAME_MS = 16.6f

        /** 触发滑动的最小位移（dp），避免轻触被误判。 */
        const val SWIPE_THRESHOLD_DP = 48f
    }
}
