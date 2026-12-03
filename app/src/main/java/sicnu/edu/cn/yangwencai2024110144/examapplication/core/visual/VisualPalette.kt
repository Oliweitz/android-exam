package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId

/**
 * 一套画布配色。画布颜色是视觉模块的 Kotlin 常量，不写入 UI 主题，
 * 避免浅色主题把画布压成灰白。
 *
 * [line] 用于主线条，[accent] 用于能量/节拍强调，[glow] 用于光晕与粒子。
 */
data class VisualPalette(
    val id: PaletteId,
    val backgroundTop: Int,
    val backgroundBottom: Int,
    val line: Int,
    val accent: Int,
    val glow: Int
)

/** 五套配色目录。颜色值固定，视觉基线与分享码都依赖它们。 */
object VisualPalettes {

    val AURORA = VisualPalette(
        id = PaletteId.AURORA,
        backgroundTop = 0xFF050A12.toInt(),
        backgroundBottom = 0xFF0A2230.toInt(),
        line = 0xFF9BF6E7.toInt(),
        accent = 0xFF38E1C8.toInt(),
        glow = 0xFF7A6BFF.toInt()
    )

    val EMBER = VisualPalette(
        id = PaletteId.EMBER,
        backgroundTop = 0xFF0E0705.toInt(),
        backgroundBottom = 0xFF2A0F08.toInt(),
        line = 0xFFFFC27A.toInt(),
        accent = 0xFFFF7A45.toInt(),
        glow = 0xFFFF4D2E.toInt()
    )

    val OCEAN = VisualPalette(
        id = PaletteId.OCEAN,
        backgroundTop = 0xFF03090F.toInt(),
        backgroundBottom = 0xFF062B3A.toInt(),
        line = 0xFF9FD9FF.toInt(),
        accent = 0xFF3FA9F5.toInt(),
        glow = 0xFF38E1C8.toInt()
    )

    val MONO = VisualPalette(
        id = PaletteId.MONO,
        backgroundTop = 0xFF08090A.toInt(),
        backgroundBottom = 0xFF1B1E21.toInt(),
        line = 0xFFF2F4F6.toInt(),
        accent = 0xFFB9C2CA.toInt(),
        glow = 0xFFFFFFFF.toInt()
    )

    val NEON = VisualPalette(
        id = PaletteId.NEON,
        backgroundTop = 0xFF0B0710.toInt(),
        backgroundBottom = 0xFF24103F.toInt(),
        line = 0xFFFF9CCB.toInt(),
        accent = 0xFFFF4FA3.toInt(),
        glow = 0xFF7A6BFF.toInt()
    )

    private val byId: Map<PaletteId, VisualPalette> = mapOf(
        PaletteId.AURORA to AURORA,
        PaletteId.EMBER to EMBER,
        PaletteId.OCEAN to OCEAN,
        PaletteId.MONO to MONO,
        PaletteId.NEON to NEON
    )

    fun of(id: PaletteId): VisualPalette = byId.getValue(id)

    val count: Int get() = byId.size
}
