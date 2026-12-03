package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/**
 * 视觉契约（team-plan 第 6.2 节）：D 侧只负责传参，不关心渲染实现。
 * 画风与配色使用枚举而非字符串，避免跨模块拼写错误；所有数值参数统一夹取到 0..1。
 *
 * 枚举顺序同时是渲染器数组下标与手势切换顺序，调整顺序会改变视觉基线。
 */
enum class VisualStyle(val label: String) {
    /** 呼吸线：随音频起伏、带呼吸与节拍脉冲的平滑波形线。 */
    BREATHING_LINE("呼吸线"),

    /** 频谱山：64 频段的多层历史山脊，随时间向前推进。 */
    SPECTRUM_RIDGE("频谱山"),

    /** 星尘粒子：固定粒子池 + 旋涡力场 + 节拍爆发。 */
    PARTICLE_NEBULA("星尘粒子"),

    /** 环形声纹：极坐标波形 + 旋转环 + 节拍扩散环。 */
    RADIAL_HALO("环形声纹")
}

/**
 * 五套配色。颜色值由 VisualPalettes 的 Kotlin 常量提供，
 * UI 主题色不参与画布渲染；枚举顺序也是上下滑动切换配色的顺序。
 */
enum class PaletteId(val label: String) {
    AURORA("极光"),
    EMBER("余烬"),
    OCEAN("深海"),
    MONO("墨白"),
    NEON("霓虹")
}

/**
 * 用户可选的渲染画质。
 *
 * - AUTO：由 QualityController 根据 p95 帧耗时自动升降档；
 * - HIGH/BALANCED/PERFORMANCE：固定档位，不再自适应。
 */
enum class RenderQuality(val label: String) {
    AUTO("自动"),
    HIGH("高清"),
    BALANCED("均衡"),
    PERFORMANCE("性能")
}

/**
 * 一帧视觉参数（不可变）。
 *
 * [style]/[palette] 是离散选择，切换时走 300–500ms 过渡；
 * 其余 6 个是 0..1 的连续参数，由工坊滑杆/预设修改，渲染层再做缓动与映射。
 *
 * 参数含义：
 * - [sensitivity]：音频电平对振幅/亮度的影响强度；
 * - [smoothing]：电平 attack/release 与频谱平滑的时间常数；
 * - [density]：粒子数量/频谱层透明度的密度；
 * - [glow]：光晕层数、宽度与强度；
 * - [lineWidth]：主线条宽度；
 * - [motion]：呼吸、旋转、粒子漂移等自发运动幅度。
 */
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

/**
 * 一个可保存/分享的视觉预设。
 *
 * [id]：内置预设用 `builtin_xxx`，用户预设用 UUID；
 * [builtIn]：内置预设只读，保存时会生成自定义副本；
 * [createdAt]/[updatedAt]：毫秒时间戳，用于作品/预设列表排序。
 */
data class VisualPreset(
    val id: String,
    val name: String,
    val params: VisualParams,
    val builtIn: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * 渲染遥测快照，供 Debug 面板/性能报告读取。
 *
 * [fps]：500ms 窗口平均帧率；
 * [p95FrameMs]：最近一帧窗口的 95 分位耗时（比平均值更能反映卡顿）；
 * [droppedFrames]：累计超过 20ms 的帧数；
 * [qualityLevel]：当前实际生效的画质档位标签。
 */
data class RenderTelemetry(
    val fps: Float = 0f,
    val p95FrameMs: Float = 0f,
    val droppedFrames: Long = 0L,
    val qualityLevel: String = RenderQuality.AUTO.label
)

/**
 * 截图时绑定的元数据，由声场页提供、数据层持久化。
 *
 * [presetId] 可为空（当前参数未保存成预设）；
 * [track]/[positionMs] 记录截图时的播放上下文，用于作品详情“重看/续播”。
 */
data class CaptureMeta(
    val title: String,
    val presetId: String?,
    val params: VisualParams,
    val track: Track?,
    val positionMs: Long
)
