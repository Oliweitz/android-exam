package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.SettingsRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AppSettings
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.ThemeMode

/**
 * 临时设置存储（SharedPreferences）。罗政（C）接入 DataStore 后可替换实现，
 * 接口与 UI 不变。
 */
class FakeSettingsRepository(context: Context) : SettingsRepository {

    private val prefs = context.applicationContext
        .getSharedPreferences("echo_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _settings.update { it.copy(themeMode = mode) }
    }

    override fun setReducedMotion(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCED_MOTION, enabled).apply()
        _settings.update { it.copy(reducedMotion = enabled) }
    }

    override fun setQuality(quality: RenderQuality) {
        prefs.edit().putString(KEY_QUALITY, quality.name).apply()
        _settings.update { it.copy(quality = quality) }
    }

    override fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING, completed).apply()
        _settings.update { it.copy(onboardingCompleted = completed) }
    }

    override fun setLastPresetId(id: String?) {
        prefs.edit().putString(KEY_LAST_PRESET, id).apply()
        _settings.update { it.copy(lastPresetId = id) }
    }

    private fun load(): AppSettings = AppSettings(
        themeMode = enumValue(prefs.getString(KEY_THEME, null), ThemeMode.SYSTEM),
        reducedMotion = prefs.getBoolean(KEY_REDUCED_MOTION, false),
        quality = enumValue(prefs.getString(KEY_QUALITY, null), RenderQuality.AUTO),
        onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING, false),
        lastPresetId = prefs.getString(KEY_LAST_PRESET, null)
    )

    private inline fun <reified T : Enum<T>> enumValue(raw: String?, fallback: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_REDUCED_MOTION = "reduced_motion"
        const val KEY_QUALITY = "render_quality"
        const val KEY_ONBOARDING = "onboarding_completed"
        const val KEY_LAST_PRESET = "last_preset_id"
    }
}
