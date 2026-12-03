package sicnu.edu.cn.yangwencai2024110144.examapplication.service

import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * 后台播放服务：Media3 MediaSessionService。
 *
 * 职责：
 *   - 前台服务 + 媒体会话，锁屏 / 下拉栏 / 蓝牙媒体按钮可控制
 *   - 通知由 MediaSessionService 的默认媒体通知提供，不再手写
 *     PlayerNotificationManager（该 API 已在新版 Media3 移除）
 *
 * 注：当前工程尚未把 PlaybackControllerImpl 的 ExoPlayer 与该服务共享，
 * 本服务只保证媒体会话与后台播放壳可启动；接真机联调时由 A（侍家豪）收口。
 */
class PlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val p = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus= */ true
            )
            .build()
        player = p
        session = MediaSession.Builder(this, p)
            .setId(SESSION_ID)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.release()
        player?.release()
        session = null
        player = null
        super.onDestroy()
    }

    companion object {
        private const val SESSION_ID = "EchoCanvasPlayback"

        /** 启动服务入口。 */
        fun start(context: Context) {
            val intent = Intent(context, PlaybackService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
