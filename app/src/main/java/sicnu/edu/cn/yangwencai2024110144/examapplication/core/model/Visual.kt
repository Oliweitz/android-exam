package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/**
 * 视觉契约（team-plan 第 6.2 节）：D 侧只负责传参，不关心渲染实现。
 * 画风与配色使用枚举而非字符串，避免跨模块拼写错误；所有数值参数统一夹取到 0..1。
 */
enum class VisualStyle(val label: String) {
    BREATHING_LINE("呼吸线"),
    SPECTRUM_RIDGE("频谱山"),
    PARTICLE_NEBULA("星尘粒子"),
    RADIAL_HALO("环形声纹")
}

enum class PaletteId(val label: String) {
    AURORA("极光"),
    EMBER("余烬"),
    OCEAN("深海"),
    MONO("墨白"),
    NEON("霓虹")
}

enum class RenderQuality(val label: String) {
    AUTO("自动"),
    HIGH("高清"),
    BALANCED("均衡"),
    PERFORMANCE("性能")
}

data class VisualParams(
    val style: VisualStyle = VisualStyle.BREATHING_LINE,
    val palette: PaletteId = PaletteId.AURORA,
    val sensitivity: Float = 0.55f,
    val smoothing: Float = 0.65f,
    val density: Float = 0.50f,
    val glow: Float = 0.60f,
    val lineWidth: Float = 0.50f,
    val motion: Float = 0.70f
) {
    /** 所有参数强制夹取到 0..1，坏数据不允许进入渲染层。 */
    fun clamped(): VisualParams = copy(
        sensitivity = sensitivity.coerceIn(0f, 1f),
        smoothing = smoothing.coerceIn(0f, 1f),
        density = density.coerceIn(0f, 1f),
        glow = glow.coerceIn(0f, 1f),
        lineWidth = lineWidth.coerceIn(0f, 1f),
        motion = motion.coerceIn(0f, 1f)
    )
}

data class VisualPreset(
    val id: String,
    val name: String,
    val params: VisualParams,
    val builtIn: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

data class RenderTelemetry(
    val fps: Float = 0f,
    val p95FrameMs: Float = 0f,
    val droppedFrames: Long = 0L,
    val qualityLevel: String = RenderQuality.AUTO.label
)

/** 截图时绑定的元数据，由声场页提供、数据层持久化。 */
data class CaptureMeta(
    val title: String,
    val presetId: String?,
    val params: VisualParams,
    val track: Track?,
    val positionMs: Long
)
