package sicnu.edu.cn.yangwencai2024110144.examapplication.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import sicnu.edu.cn.yangwencai2024110144.examapplication.MainActivity
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.EchoCanvasApp

/**
 * 后台播放服务：Media3 MediaSessionService。
 *
 * 与 [sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.PlaybackControllerImpl]
 * **共用同一个 ExoPlayer**，因此前台 UI、通知栏、锁屏、耳机按键控制的是同一份播放状态。
 * 通知与前台生命周期由 MediaSessionService 自动托管。
 */
@OptIn(markerClass = [UnstableApi::class])
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        // 关键：复用 App 内的同一个 ExoPlayer，而不是新建播放器，
        // 这样通知栏/锁屏/蓝牙按键与前台 UI 控制的是同一份播放状态。
        val controller = (application as EchoCanvasApp).container.playback
        session = MediaSession.Builder(this, controller.exoPlayer)
            .setId(SESSION_ID)
            // 点击通知/锁屏卡片回到 App，避免只回到系统媒体面板
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()
    }

    /** 系统/外部控制器连接时返回会话 */
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** 用户从最近任务划掉 App 时：若没在播放就顺手回收服务，避免常驻 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        // 用户划掉任务且没有在播放时，顺手回收服务
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        private const val SESSION_ID = "EchoCanvasPlayback"

        /** 由播放控制器在开始播放时调用；服务内部直接复用 App 的播放器。 */
        fun start(context: Context) {
            // 播放都由前台用户操作触发；若系统限制后台启动则忽略，前台播放不受影响
            runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
        }
    }
}
