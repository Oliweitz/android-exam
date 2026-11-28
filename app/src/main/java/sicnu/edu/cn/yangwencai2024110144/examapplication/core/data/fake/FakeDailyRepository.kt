package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.DailyRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Achievement
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.DailyCard
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 临时每日灵感/成就实现，正式版由罗政（C）接入 Room 与规则引擎。 */
class FakeDailyRepository : DailyRepository {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val today = dateFormat.format(Date())

    private val _today = MutableStateFlow(
        DailyCard(date = today, prompt = promptForToday(), streakDays = 3, artworkCountToday = 0)
    )
    private val _achievements = MutableStateFlow(seedAchievements())

    override fun observeToday(): Flow<DailyCard> = _today.asStateFlow()

    override fun observeAchievements(): Flow<List<Achievement>> = _achievements.asStateFlow()

    override suspend fun onArtworkSaved(artwork: Artwork) {
        _today.update { it.copy(artworkCountToday = it.artworkCountToday + 1) }
        val firstId = "first_artwork"
        _achievements.update { list ->
            list.map { achievement ->
                when (achievement.id) {
                    firstId -> if (achievement.isUnlocked) achievement else achievement.copy(
                        progress = achievement.target,
                        unlockedAt = System.currentTimeMillis()
                    )
                    "five_artworks" -> achievement.copy(
                        progress = (achievement.progress + 1).coerceAtMost(achievement.target),
                        unlockedAt = if (achievement.progress + 1 >= achievement.target) {
                            achievement.unlockedAt ?: System.currentTimeMillis()
                        } else {
                            achievement.unlockedAt
                        }
                    )
                    else -> achievement
                }
            }
        }
    }

    override suspend fun onVoiceSketchSaved(artwork: Artwork) = onArtworkSaved(artwork)

    private fun promptForToday(): String {
        val dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        return PROMPTS[dayOfYear % PROMPTS.size]
    }

    private fun seedAchievements(): List<Achievement> = listOf(
        Achievement("first_artwork", "第一笔", "保存第一幅声绘作品", 0, 1),
        Achievement("five_artworks", "五线谱", "累计保存 5 幅作品", 1, 5),
        Achievement("seven_streak", "一周呼吸", "连续创作 7 天", 3, 7),
        Achievement("all_styles", "四种画风", "四种画风各创作一次", 2, 4),
        Achievement("mic_artist", "麦克风画家", "用麦克风完成一幅作品", 0, 1),
        Achievement("night_owl", "深夜声场", "在 23:00 后创作一幅作品", 0, 1)
    )

    private companion object {
        val PROMPTS = listOf(
            "把今天的风，画成一条线",
            "让低频成为山脊",
            "把心跳的节奏交给星尘",
            "用最短的线，描最长的呼吸",
            "把雨声折叠成一圈光环",
            "让沉默也成为颜色"
        )
    }
}
