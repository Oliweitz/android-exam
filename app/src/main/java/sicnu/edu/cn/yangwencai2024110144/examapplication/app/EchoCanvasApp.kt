package sicnu.edu.cn.yangwencai2024110144.examapplication.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.ThemeMode

/**
 * 进程入口：创建全局 AppContainer，并在进程级应用主题。
 * 答辩要点：依赖装配与主题状态都收敛在 Application，Activity/Fragment 之间不互相持有。
 */
class EchoCanvasApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        applyThemeMode(container.settings.settings.value.themeMode)
    }

    /** 主题切换统一走这里，保证进程内所有 Activity 一致。 */
    fun applyThemeMode(mode: ThemeMode) {
        AppCompatDelegate.setDefaultNightMode(
            when (mode) {
                ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            }
        )
    }
}
