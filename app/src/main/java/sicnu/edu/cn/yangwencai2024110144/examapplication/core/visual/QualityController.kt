package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality

/** 实际生效的画质档位。用户选 AUTO 时，由控制器在这三档之间自动升降。 */
enum class QualityTier(val label: String) {
    HIGH("高清"),
    BALANCED("均衡"),
    PERFORMANCE("性能")
}

/**
 * 画质档位对应的渲染预算。画风/背景/粒子都从这里读取上限，
 * 保证“降档”同时压低分辨率缩放、粒子数与光晕层数。
 *
 * [renderScale]：先按比例渲染到离屏位图再放大，降低像素填充成本；
 * [particleCap]：粒子池最多活跃多少粒子；
 * [ridgeHistory]：频谱山保留多少帧历史；
 * [glowPasses]：光晕叠加层数；
 * [agsl]：是否允许使用 API 33+ 的 AGSL 光晕。
 */
data class QualityProfile(
    val tier: QualityTier,
    val renderScale: Float,
    val particleCap: Int,
    val ridgeHistory: Int,
    val glowPasses: Int,
    val agsl: Boolean
) {
    companion object {
        /** 高清：全分辨率、最多粒子/历史/光晕，允许 AGSL。 */
        val HIGH = QualityProfile(
            tier = QualityTier.HIGH,
            renderScale = 1f,
            particleCap = 220,
            ridgeHistory = 56,
            glowPasses = 3,
            agsl = true
        )

        /** 均衡：默认档，分辨率不降，但粒子与历史减半左右。 */
        val BALANCED = QualityProfile(
            tier = QualityTier.BALANCED,
            renderScale = 1f,
            particleCap = 140,
            ridgeHistory = 40,
            glowPasses = 2,
            agsl = true
        )

        /** 性能：72% 分辨率离屏渲染 + 粒子上限最低 + 关闭 AGSL，优先保证帧率。 */
        val PERFORMANCE = QualityProfile(
            tier = QualityTier.PERFORMANCE,
            renderScale = 0.72f,
            particleCap = 72,
            ridgeHistory = 24,
            glowPasses = 1,
            agsl = false
        )

        fun forTier(tier: QualityTier): QualityProfile = when (tier) {
            QualityTier.HIGH -> HIGH
            QualityTier.BALANCED -> BALANCED
            QualityTier.PERFORMANCE -> PERFORMANCE
        }
    }
}

/**
 * 自适应画质控制器（纯 Kotlin，可单测）。
 *
 * - 固定档位：完全按用户选择，不做自适应。
 * - AUTO：默认均衡；连续多窗口 p95 超阈值才降档，连续更多窗口足够快才升档，
 *   通过滞回避免画质来回抖动。
 *
 * 核心思路是“慢降快升的反面”：降档只需 [slowWindowsToDowngrade] 个慢窗口，
 * 升档却要 [fastWindowsToUpgrade] 个快窗口，且中途一旦落回正常区间就清零计数，
 * 这样偶发卡顿不会让画质跳来跳去。
 *
 * @param framesPerWindow 每个统计窗口的帧数（默认 60 帧 ≈ 1 秒）
 * @param slowFrameMs p95 超过它视为“慢窗口”
 * @param fastFrameMs p95 低于它视为“快窗口”
 */
class QualityController(
    private val framesPerWindow: Int = 60,
    private val slowFrameMs: Float = 19.5f,
    private val fastFrameMs: Float = 12.5f,
    private val slowWindowsToDowngrade: Int = 2,
    private val fastWindowsToUpgrade: Int = 4
) {

    /** 最近一个窗口的逐帧耗时；环形写入，避免分配。 */
    private val samples = FloatArray(framesPerWindow)

    /** 计算 p95 时的排序副本；排序会打乱顺序，所以不能直接排 [samples]。 */
    private val sorted = FloatArray(framesPerWindow)
    private var sampleIndex = 0
    private var sampleCount = 0
    private var windowFrames = 0
    private var slowWindows = 0
    private var fastWindows = 0
    private var setting: RenderQuality = RenderQuality.AUTO
    private var tier: QualityTier = QualityTier.BALANCED

    /** 当前实际生效的渲染预算；VisualizerView 每帧读取它。 */
    var profile: QualityProfile = QualityProfile.BALANCED
        private set

    /** 最近一个窗口的 p95 帧耗时，供遥测/诊断面板展示。 */
    var p95FrameMs: Float = 0f
        private set

    /**
     * 切换用户设置。AUTO 与 BALANCED 都从均衡档开始；
     * 切档时清空升降计数，避免把上一档的“情绪”带过来。
     */
    fun setSetting(newSetting: RenderQuality) {
        if (setting == newSetting) return
        setting = newSetting
        slowWindows = 0
        fastWindows = 0
        tier = when (newSetting) {
            RenderQuality.AUTO, RenderQuality.BALANCED -> QualityTier.BALANCED
            RenderQuality.HIGH -> QualityTier.HIGH
            RenderQuality.PERFORMANCE -> QualityTier.PERFORMANCE
        }
        publish()
    }

    /**
     * 每渲染完一帧调用一次，喂入该帧耗时（毫秒）。
     *
     * 采集一个窗口（[framesPerWindow] 帧）后计算 p95；只有 AUTO 模式才据此升降档，
     * 固定档位只更新遥测，不改变 [profile]。返回当前应使用的渲染预算。
     */
    fun onFrame(frameMs: Float): QualityProfile {
        // 异常耗时（NaN/负数/极大值）会被夹取，避免污染统计。
        val sample = if (frameMs.isFinite()) frameMs.coerceIn(0.1f, 250f) else 16.6f
        samples[sampleIndex] = sample
        sampleIndex = (sampleIndex + 1) % framesPerWindow
        if (sampleCount < framesPerWindow) sampleCount++
        windowFrames++
        if (windowFrames >= framesPerWindow && sampleCount == framesPerWindow) {
            windowFrames = 0
            computeP95()
            if (setting == RenderQuality.AUTO) adapt()
        }
        return profile
    }

    /** 把窗口内耗时排序后取 95 分位；p95 比平均值更能反映“卡顿尾巴”。 */
    private fun computeP95() {
        System.arraycopy(samples, 0, sorted, 0, framesPerWindow)
        sorted.sort()
        val index = ((framesPerWindow - 1) * 0.95f).toInt()
            .coerceIn(0, framesPerWindow - 1)
        p95FrameMs = sorted[index]
    }

    /**
     * AUTO 模式的升降档状态机：
     * - 连续慢窗口达到阈值 → 降一档（已到性能档则停在原地）；
     * - 连续快窗口达到更高阈值 → 升一档（已到高清档则停在原地）；
     * - 落在中间区间 → 两个计数都清零，表示“当前档位合适”。
     */
    private fun adapt() {
        when {
            p95FrameMs > slowFrameMs -> {
                fastWindows = 0
                slowWindows++
                if (tier == QualityTier.PERFORMANCE) {
                    slowWindows = 0
                } else if (slowWindows >= slowWindowsToDowngrade) {
                    slowWindows = 0
                    tier = if (tier == QualityTier.HIGH) {
                        QualityTier.BALANCED
                    } else {
                        QualityTier.PERFORMANCE
                    }
                    publish()
                }
            }

            p95FrameMs < fastFrameMs -> {
                slowWindows = 0
                fastWindows++
                if (tier == QualityTier.HIGH) {
                    fastWindows = 0
                } else if (fastWindows >= fastWindowsToUpgrade) {
                    fastWindows = 0
                    tier = if (tier == QualityTier.PERFORMANCE) {
                        QualityTier.BALANCED
                    } else {
                        QualityTier.HIGH
                    }
                    publish()
                }
            }

            else -> {
                slowWindows = 0
                fastWindows = 0
            }
        }
    }

    /** 把档位转换成不可变的 QualityProfile 快照，供渲染层读取。 */
    private fun publish() {
        profile = QualityProfile.forTier(tier)
    }
}
