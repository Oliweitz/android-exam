package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/** 主题模式，写入 DataStore/SharedPreferences。 */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

/** 全局设置快照；onboardingCompleted/lastPresetId 也由仓储统一持久化。 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reducedMotion: Boolean = false,
    val quality: RenderQuality = RenderQuality.AUTO,
    val onboardingCompleted: Boolean = false,
    val lastPresetId: String? = null
)
