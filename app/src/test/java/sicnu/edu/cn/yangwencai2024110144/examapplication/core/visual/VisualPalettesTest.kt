package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId

/**
 * 配色目录回归测试：五套配色必须齐全、背景保持深色、
 * 主线/强调色在深色画布上达到 WCAG 对比度门槛，且主色彼此可区分。
 */
class VisualPalettesTest {

    /**
     * 每个 PaletteId 都能取到配色，背景相对亮度 < 0.08（保持“墨黑画布”），
     * 且目录数量与枚举数量一致（新增枚举必须补配色）。
     */
    @Test
    fun everyPaletteIdResolvesToItself() {
        for (id in PaletteId.entries) {
            val palette = VisualPalettes.of(id)
            assertEquals(id, palette.id)
            assertTrue(
                "palette background must stay dark: $id",
                RenderMath.relativeLuminance(palette.backgroundTop) < 0.08f
            )
            assertTrue(
                "palette background must stay dark: $id",
                RenderMath.relativeLuminance(palette.backgroundBottom) < 0.08f
            )
        }
        assertEquals(PaletteId.entries.size, VisualPalettes.count)
    }

    /**
     * 在渐变两端都检查可读性：主线 ≥4:1，强调色 ≥3:1。
     * 这样无论画布当前显示的是背景上半还是下半，线条都看得清。
     */
    @Test
    fun lineAndAccentKeepReadableContrast() {
        for (id in PaletteId.entries) {
            val palette = VisualPalettes.of(id)
            for (background in intArrayOf(palette.backgroundTop, palette.backgroundBottom)) {
                val lineRatio = RenderMath.contrastRatio(palette.line, background)
                val accentRatio = RenderMath.contrastRatio(palette.accent, background)
                assertTrue("line contrast too low for $id: $lineRatio", lineRatio >= 4f)
                assertTrue("accent contrast too low for $id: $accentRatio", accentRatio >= 3f)
            }
        }
    }

    /** 五套配色的主线颜色必须两两不同，否则用户切换配色时“看不出变化”。 */
    @Test
    fun palettesUseDistinctPrimaryColors() {
        val lines = PaletteId.entries.map { VisualPalettes.of(it).line }.toSet()
        assertEquals(PaletteId.entries.size, lines.size)
    }
}
