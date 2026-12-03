package sicnu.edu.cn.yangwencai2024110144.examapplication

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.EchoCanvasApp
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.ActivityMainBinding

/**
 * 单 Activity 壳：四 Tab 导航 + 全局迷你播放器。
 * 页面细节在 feature 各模块，这里只负责装配、系统栏与跨页面状态。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val container get() = (application as EchoCanvasApp).container

    private var notificationPermissionAsked = false
    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupNavigation()
        setupMiniPlayer()
        applySystemBarInsets()
    }

    private fun setupNavigation() {
        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment
        val navController = navHostFragment.navController

        // 底部导航与 NavController 双向绑定，Tab 切换与返回栈都交给 Navigation 管理。
        binding.bottomNav.setupWithNavController(navController)
        navController.addOnDestinationChangedListener { _, destination, _ ->
            updateChrome(destination.id)
        }
        updateChrome(navController.currentDestination?.id)
        binding.miniPlayer.setOnClickListener {
            binding.bottomNav.selectedItemId = R.id.nav_stage
        }
    }

    /** 引导页隐藏底部 Tab 与迷你播放器，避免与首次体验争抢注意力。 */
    private fun updateChrome(destinationId: Int?) {
        val isOnboarding = destinationId == R.id.nav_onboarding
        binding.bottomNav.isVisible = !isOnboarding
        binding.miniPlayer.isVisible = !isOnboarding && destinationId != R.id.nav_stage
    }

    /** 迷你播放器订阅全局播放状态，四个 Tab 与详情页看到的进度/曲目始终一致。 */
    private fun setupMiniPlayer() {
        val playback = container.playback
        binding.miniPlayPause.setOnClickListener { playback.playPause() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                playback.state.collect { state ->
                    if (state.isPlaying) ensureNotificationPermission()
                    binding.miniTitle.text =
                        state.current?.title ?: getString(R.string.mini_player_idle)
                    binding.miniSubtitle.text =
                        state.current?.artist ?: getString(R.string.app_tagline)
                    binding.miniPlayPause.setImageResource(
                        if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                    )
                    binding.miniPlayPause.contentDescription = getString(
                        if (state.isPlaying) R.string.stage_pause else R.string.stage_play
                    )
                    binding.miniProgress.progress = if (state.durationMs > 0L) {
                        (state.positionMs * 100 / state.durationMs).toInt()
                    } else {
                        0
                    }
                }
            }
        }
    }

    /** Android 13+ 媒体通知需要通知权限，首次播放时申请一次。 */
    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notificationPermissionAsked) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionAsked = true
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.navHost.updatePadding(top = bars.top)
            binding.bottomNav.updatePadding(bottom = bars.bottom)
            insets
        }
    }
}
