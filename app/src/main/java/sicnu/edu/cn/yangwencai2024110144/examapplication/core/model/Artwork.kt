package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

data class Artwork(
    val id: Long,
    val title: String,
    val imagePath: String,
    val thumbPath: String,
    val audioPath: String? = null,
    val params: VisualParams,
    val presetId: String? = null,
    val trackMediaId: Long? = null,
    val trackTitle: String? = null,
    val trackArtist: String? = null,
    val positionMs: Long = 0L,
    val capturedAt: Long = 0L,
    val favorite: Boolean = false
)

data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int = 0
)

data class DailyCard(
    val date: String,
    val prompt: String,
    val streakDays: Int = 0,
    val artworkCountToday: Int = 0
)

data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    val progress: Int = 0,
    val target: Int = 1,
    val unlockedAt: Long? = null
) {
    val isUnlocked: Boolean get() = unlockedAt != null
}
