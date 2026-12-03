package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId

class VisualPalettesTest {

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

    @Test
    fun palettesUseDistinctPrimaryColors() {
        val lines = PaletteId.entries.map { VisualPalettes.of(it).line }.toSet()
        assertEquals(PaletteId.entries.size, lines.size)
    }
}
