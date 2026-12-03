package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId

/**
 * 一套画布配色。画布颜色是视觉模块的 Kotlin 常量，不写入 UI 主题，
 * 避免浅色主题把画布压成灰白。
 *
 * 颜色角色：
 * - [backgroundTop]/[backgroundBottom]：斜向深空渐变的起止色；
 * - [line]：主线条/主轮廓，要求与背景高对比；
 * - [accent]：能量、节拍强调色，用于填充与次级线条；
 * - [glow]：光晕、粒子与暗角边缘的发光色。
 *
 * 同一套配色会同时用于屏幕渲染与离屏截图/海报，保证输出一致。
 */
data class VisualPalette(
    val id: PaletteId,
    val backgroundTop: Int,
    val backgroundBottom: Int,
    val line: Int,
    val accent: Int,
    val glow: Int
)

/**
 * 五套配色目录。颜色值固定，视觉基线与分享码都依赖它们。
 *
 * 所有背景都保持深色（相对亮度 < 0.08），这样在浅色主题下画布依然是
 * “墨黑画布 + 极光点睛”的品牌观感；对比度由 [VisualPalettesTest] 单测守住。
 */
object VisualPalettes {

    /** 极光：蓝黑底 + 青绿主线 + 紫蓝光晕，默认配色，最接近品牌主视觉。 */
    val AURORA = VisualPalette(
        id = PaletteId.AURORA,
        backgroundTop = 0xFF050A12.toInt(),
        backgroundBottom = 0xFF0A2230.toInt(),
        line = 0xFF9BF6E7.toInt(),
        accent = 0xFF38E1C8.toInt(),
        glow = 0xFF7A6BFF.toInt()
    )

    /** 余烬：棕黑底 + 暖橙线条，适合低频、鼓点强的音乐。 */
    val EMBER = VisualPalette(
        id = PaletteId.EMBER,
        backgroundTop = 0xFF0E0705.toInt(),
        backgroundBottom = 0xFF2A0F08.toInt(),
        line = 0xFFFFC27A.toInt(),
        accent = 0xFFFF7A45.toInt(),
        glow = 0xFFFF4D2E.toInt()
    )

    /** 深海：近黑蓝底 + 冰蓝线条 + 青色光晕，偏冷静、适合氛围音乐。 */
    val OCEAN = VisualPalette(
        id = PaletteId.OCEAN,
        backgroundTop = 0xFF03090F.toInt(),
        backgroundBottom = 0xFF062B3A.toInt(),
        line = 0xFF9FD9FF.toInt(),
        accent = 0xFF3FA9F5.toInt(),
        glow = 0xFF38E1C8.toInt()
    )

    /** 墨白：几乎无彩度的黑灰底 + 白线，适合演示“纯形态”的视觉。 */
    val MONO = VisualPalette(
        id = PaletteId.MONO,
        backgroundTop = 0xFF08090A.toInt(),
        backgroundBottom = 0xFF1B1E21.toInt(),
        line = 0xFFF2F4F6.toInt(),
        accent = 0xFFB9C2CA.toInt(),
        glow = 0xFFFFFFFF.toInt()
    )

    /** 霓虹：紫黑底 + 粉线 + 紫蓝光晕，舞台感最强，适合电子/流行。 */
    val NEON = VisualPalette(
        id = PaletteId.NEON,
        backgroundTop = 0xFF0B0710.toInt(),
        backgroundBottom = 0xFF24103F.toInt(),
        line = 0xFFFF9CCB.toInt(),
        accent = 0xFFFF4FA3.toInt(),
        glow = 0xFF7A6BFF.toInt()
    )

    /** PaletteId → 配色的索引表；`of()` 走查表而不是 when，新增配色只需改这里。 */
    private val byId: Map<PaletteId, VisualPalette> = mapOf(
        PaletteId.AURORA to AURORA,
        PaletteId.EMBER to EMBER,
        PaletteId.OCEAN to OCEAN,
        PaletteId.MONO to MONO,
        PaletteId.NEON to NEON
    )

    /** 按枚举取配色；每个 PaletteId 都必须有定义，缺失会在开发期直接抛异常。 */
    fun of(id: PaletteId): VisualPalette = byId.getValue(id)

    /** 配色总数，单测用它校验目录完整性。 */
    val count: Int get() = byId.size
}
