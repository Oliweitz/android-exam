package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality

enum class QualityTier(val label: String) {
    HIGH("高清"),
    BALANCED("均衡"),
    PERFORMANCE("性能")
}

/**
 * 画质档位对应的渲染预算。画风/背景/粒子都从这里读取上限，
 * 保证“降档”同时压低分辨率缩放、粒子数与光晕层数。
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
        val HIGH = QualityProfile(
            tier = QualityTier.HIGH,
            renderScale = 1f,
            particleCap = 220,
            ridgeHistory = 56,
            glowPasses = 3,
            agsl = true
        )

        val BALANCED = QualityProfile(
            tier = QualityTier.BALANCED,
            renderScale = 1f,
            particleCap = 140,
            ridgeHistory = 40,
            glowPasses = 2,
            agsl = true
        )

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
 */
class QualityController(
    private val framesPerWindow: Int = 60,
    private val slowFrameMs: Float = 19.5f,
    private val fastFrameMs: Float = 12.5f,
    private val slowWindowsToDowngrade: Int = 2,
    private val fastWindowsToUpgrade: Int = 4
) {

    private val samples = FloatArray(framesPerWindow)
    private val sorted = FloatArray(framesPerWindow)
    private var sampleIndex = 0
    private var sampleCount = 0
    private var windowFrames = 0
    private var slowWindows = 0
    private var fastWindows = 0
    private var setting: RenderQuality = RenderQuality.AUTO
    private var tier: QualityTier = QualityTier.BALANCED

    var profile: QualityProfile = QualityProfile.BALANCED
        private set

    var p95FrameMs: Float = 0f
        private set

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

    fun onFrame(frameMs: Float): QualityProfile {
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

    private fun computeP95() {
        System.arraycopy(samples, 0, sorted, 0, framesPerWindow)
        sorted.sort()
        val index = ((framesPerWindow - 1) * 0.95f).toInt()
            .coerceIn(0, framesPerWindow - 1)
        p95FrameMs = sorted[index]
    }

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

    private fun publish() {
        profile = QualityProfile.forTier(tier)
    }
}
