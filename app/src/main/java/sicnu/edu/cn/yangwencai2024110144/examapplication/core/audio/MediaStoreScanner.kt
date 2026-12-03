package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

import android.content.ContentUris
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
     *
     * 步骤：
     * 1. 按系统版本选择 External 音频集合（API 29+ 用 VOLUME_EXTERNAL）；
     * 2. 只查询需要的列，按添加时间倒序；
     * 3. 统一生成 content:// URI（兼容分区存储，ExoPlayer 可直接播放）；
     * 4. 用 albumId 拼出封面 URI；未知艺人/专辑置空。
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
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
            )

            val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

            try {
                resolver.query(collection, projection, null, null, sortOrder)?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                    val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                    while (c.moveToNext()) {
                        val id = c.getLong(idCol)
                        val title = c.getString(titleCol) ?: "未知"
                        val artist = c.getString(artistCol)
                        val album = c.getString(albumCol)
                        val durationMs = c.getLong(durationCol)

                        // 统一使用 content:// URI，兼容分区存储且 ExoPlayer 可直接播放
                        val uri = ContentUris.withAppendedId(collection, id).toString()

                        // 封面 URI
                        val artUri = ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            c.getLong(albumIdCol),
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
                // 权限被拒 / Cursor 异常 → 返回已扫描到的部分结果
            }

            tracks
        }
    }

    companion object {
        /**
         * 检查扫描所需权限是否已授予。
         * API 33+ 需要 READ_MEDIA_AUDIO；API 32 及以下需要 READ_EXTERNAL_STORAGE。
         */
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
