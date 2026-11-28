package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import kotlinx.coroutines.flow.StateFlow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.AppSettings
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.RenderQuality
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.ThemeMode

/** 设置读写契约，落盘方式由实现决定（推荐 DataStore）。 */
interface SettingsRepository {
    val settings: StateFlow<AppSettings>
    fun setThemeMode(mode: ThemeMode)
    fun setReducedMotion(enabled: Boolean)
    fun setQuality(quality: RenderQuality)
    fun setOnboardingCompleted(completed: Boolean)
    fun setLastPresetId(id: String?)
}
