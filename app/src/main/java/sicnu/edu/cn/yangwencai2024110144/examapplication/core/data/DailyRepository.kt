package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import kotlinx.coroutines.flow.Flow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Achievement
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.DailyCard

/** 每日灵感与成就契约。实现由罗政（C）提供。 */
interface DailyRepository {
    fun observeToday(): Flow<DailyCard>
    fun observeAchievements(): Flow<List<Achievement>>
    suspend fun onArtworkSaved(artwork: Artwork)
    suspend fun onVoiceSketchSaved(artwork: Artwork)
}
