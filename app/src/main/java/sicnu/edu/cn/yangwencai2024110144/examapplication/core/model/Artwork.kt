package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/**
 * 作品快照：截图时同时保存图片、视觉参数与播放上下文。
 * imagePath/thumbPath 是相对 filesDir 的路径，换设备或换存储目录时不会失效。
 */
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

/** 歌单摘要，曲目明细由 LibraryRepository 维护。 */
data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int = 0
)

/** 每日一绘卡片：日期、灵感提示与连续创作天数。 */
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
