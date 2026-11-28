package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import kotlinx.coroutines.flow.Flow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset

/** 预设仓储契约。实现由罗政（C）提供。 */
interface PresetRepository {
    fun observeAll(): Flow<List<VisualPreset>>
    suspend fun get(id: String): VisualPreset?
    suspend fun save(preset: VisualPreset)
    suspend fun delete(id: String)
}
