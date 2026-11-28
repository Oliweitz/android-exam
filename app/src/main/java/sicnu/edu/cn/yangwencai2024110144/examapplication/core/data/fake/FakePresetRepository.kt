package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.PresetRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle

/** 内存版预设仓储 + 内置种子，供声场/工坊联调使用，罗政（C）接入 Room 后替换。 */
class FakePresetRepository : PresetRepository {

    private val now = System.currentTimeMillis()
    private val _presets = MutableStateFlow(seedPresets())

    override fun observeAll(): Flow<List<VisualPreset>> = _presets.asStateFlow()

    override suspend fun get(id: String): VisualPreset? =
        _presets.value.firstOrNull { it.id == id }

    override suspend fun save(preset: VisualPreset) {
        _presets.update { list ->
            val index = list.indexOfFirst { it.id == preset.id }
            if (index >= 0) list.toMutableList().also { it[index] = preset } else list + preset
        }
    }

    override suspend fun delete(id: String) {
        _presets.update { list -> list.filterNot { it.id == id && !it.builtIn } }
    }

    private fun seedPresets(): List<VisualPreset> = listOf(
        VisualPreset(
            id = "builtin_breath_aurora",
            name = "极光呼吸",
            params = VisualParams(style = VisualStyle.BREATHING_LINE, palette = PaletteId.AURORA),
            builtIn = true, createdAt = now, updatedAt = now
        ),
        VisualPreset(
            id = "builtin_ridge_ember",
            name = "余烬山脊",
            params = VisualParams(
                style = VisualStyle.SPECTRUM_RIDGE,
                palette = PaletteId.EMBER,
                sensitivity = 0.68f,
                glow = 0.72f
            ),
            builtIn = true, createdAt = now, updatedAt = now
        ),
        VisualPreset(
            id = "builtin_nebula_ocean",
            name = "深海星尘",
            params = VisualParams(
                style = VisualStyle.PARTICLE_NEBULA,
                palette = PaletteId.OCEAN,
                density = 0.72f,
                smoothing = 0.45f
            ),
            builtIn = true, createdAt = now, updatedAt = now
        ),
        VisualPreset(
            id = "builtin_halo_mono",
            name = "墨白声纹",
            params = VisualParams(
                style = VisualStyle.RADIAL_HALO,
                palette = PaletteId.MONO,
                lineWidth = 0.35f,
                motion = 0.5f
            ),
            builtIn = true, createdAt = now, updatedAt = now
        )
    )
}
