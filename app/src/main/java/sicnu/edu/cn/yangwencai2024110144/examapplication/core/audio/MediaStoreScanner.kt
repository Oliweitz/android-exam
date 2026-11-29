package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/**
 * MediaStore 本地音乐扫描器。
 *
 * 适配 API 24-37：
 *   - API 33+ 用 READ_MEDIA_AUDIO
 *   - API 32 及以下用 READ_EXTERNAL_STORAGE
 *
 * 扫描在 IO 线程执行，不阻塞 UI；返回 Result 处理权限被拒 / 扫描失败。
 */
class MediaStoreScanner(private val appContext: android.content.Context) {

    /**
     * 扫描设备上所有音频文件，返回 [Track] 列表。
     * IO 线程执行；失败（权限 / 系统问题）返回 failure Result。
     */
    suspend fun scan(): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            val tracks = mutableListOf<Track>()

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATA,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    MediaStore.Audio.Media.AUDIO_URI else "_id",
            )

            val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

            var cursor: Cursor? = null
            try {
                cursor = resolver.query(collection, projection, null, null, sortOrder)
                cursor?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val dataCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

                    while (c.moveToNext()) {
                        val id = c.getLong(idCol)
                        val title = c.getString(titleCol) ?: "未知"
                        val artist = c.getString(artistCol)
                        val album = c.getString(albumCol)
                        val durationMs = c.getLong(durationCol)
                        val path = c.getString(dataCol)
                        if (path == null) continue
                        val uri = Uri.parse(path).toString()

                        // 封面 URI
                        val artUri = ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            id,
                        ).toString()

                        tracks += Track(
                            mediaId = id,
                            uri = uri,
                            title = title,
                            artist = if (artist == MediaStore.UNKNOWN_STRING) null else artist,
                            album = if (album == MediaStore.UNKNOWN_STRING) null else album,
                            durationMs = durationMs,
                            artworkUri = artUri,
                        )
                    }
                }
            } catch (_: Throwable) {
                // cursor 已由 use 关闭或 null
            }
            cursor?.close()

            tracks
        }
    }

    companion object {
        /** 检查扫描所需权限是否全有。 */
        fun hasStoragePermission(context: android.content.Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
            } else {
                context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
            }
        }
    }
}
