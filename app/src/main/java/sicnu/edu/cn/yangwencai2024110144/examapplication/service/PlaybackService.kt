package sicnu.edu.cn.yangwencai2024110144.examapplication.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.ui.PlayerNotificationManager
import sicnu.edu.cn.yangwencai2024110144.examapplication.MainActivity
import sicnu.edu.cn.yangwencai2024110144.examapplication.R

/**
 * 后台播放服务：Media3 MediaSessionService。
 *
 * 职责：
 *   - 前台服务 + 媒体通知，锁屏 / 下拉栏可控制
 *   - 维护一个 MediaSession，系统 / 耳机 / 蓝牙的媒体按钮走这里
 *   - 保持 ExoPlayer 在后台持续播放
 *
 * 注：这是 Service 壳——真正的播放控制和帧采集由 [core.audio.PlaybackControllerImpl] 持有
 * 同一个 ExoPlayer（通过 app singleton / 后续集成）。本 Service 只负责"让后台能播、能通知"。
 */
@OptIn(markerClass = [UnstableApi::class])
class PlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var notificationManager: PlayerNotificationManager? = null

    override fun onCreate() {
        super.onCreate()

        val p = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus= */ true,
            )
            .build()
        player = p

        session = MediaSession.Builder(this, p)
            .setId("EchoCanvasPlayback")
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): MediaSession.Result {
                    return MediaSession.Result(mediaItems)
                }
            })
            .build()

        // 通知栏
        notificationManager = PlayerNotificationManager.Builder(
            this,
            NOTIFICATION_ID,
            CHANNEL_ID,
        )
            .setMediaDescriptionAdapter(DescriptionAdapter())
            .setNotificationListener(object : PlayerNotificationManager.NotificationListener {
                override fun onNotificationCancelled(notificationId: Int, dismissedByUser: Boolean) {
                    stopSelf()
                }
                override fun onNotificationPosted(
                    notificationId: Int,
                    notification: Notification,
                    ongoing: Boolean,
                ) {
                    // no-op
                }
            })
            .build()
            .also {
                it.setPlayer(p)
                it.setMediaSessionToken(session?.sessionCompatToken)
            }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        notificationManager?.setPlayer(null)
        session?.release()
        player?.release()
        notificationManager = null
        session = null
        player = null
        super.onDestroy()
    }

    private inner class DescriptionAdapter : PlayerNotificationManager.MediaDescriptionAdapter {
        override fun getCurrentContentTitle(player: androidx.media3.common.Player): CharSequence {
            return player.currentMediaItem?.mediaMetadata?.title?.toString()
                ?: getString(R.string.app_name)
        }
        override fun getCurrentContentText(player: androidx.media3.common.Player): CharSequence? {
            return player.currentMediaItem?.mediaMetadata?.artist?.toString()
        }
        override fun getCurrentLargeIcon(
            player: androidx.media3.common.Player,
            callback: PlayerNotificationManager.BitmapCallback,
        ): Bitmap? = null

        override fun createCurrentContentIntent(player: androidx.media3.common.Player): PendingIntent? {
            val intent = Intent(this@PlaybackService, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                this@PlaybackService,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "echocanvas_playback"

        /** 启动服务入口 */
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
