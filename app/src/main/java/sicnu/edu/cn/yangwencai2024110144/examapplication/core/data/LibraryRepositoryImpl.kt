package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio.MediaStoreScanner
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Playlist
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/**
 * 真实曲库实现：
 *   1. MediaStore 扫描设备上的本地音乐（需音乐读取权限）
 *   2. 用户通过系统文件选择器导入的音频（SAF 持久化 URI）
 *   3. 收藏与歌单写入 SharedPreferences，重启后保留
 */
class LibraryRepositoryImpl(context: Context) : LibraryRepository {

    private val appContext = context.applicationContext
    private val scanner = MediaStoreScanner(appContext)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    private val _favorites = MutableStateFlow(loadFavorites())
    private val _playlists = MutableStateFlow(loadPlaylists())

    private val importedTracks: MutableList<Track> = loadImportedTracks().toMutableList()

    override fun observeFavorites(): Flow<List<Track>> =
        combine(_tracks, _favorites) { tracks, favorites ->
            tracks.filter { it.mediaId in favorites }
        }

    override fun observePlaylists(): Flow<List<Playlist>> = _playlists.asStateFlow()

    override suspend fun refreshLibrary(): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val scanned = if (MediaStoreScanner.hasStoragePermission(appContext)) {
                scanner.scan().getOrElse { emptyList() }
            } else {
                emptyList()
            }
            val merged = (importedTracks + scanned).distinctBy { it.uri }
            _tracks.value = merged
            merged
        }
    }

    override suspend fun importTracks(uris: List<Uri>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = _tracks.value.map { it.uri }.toMutableSet()
            var added = 0
            uris.forEach { uri ->
                val key = uri.toString()
                if (key in existing) return@forEach
                val track = readTrackMeta(uri) ?: return@forEach
                importedTracks += track
                existing += key
                added++
            }
            if (added > 0) {
                persistImportedTracks()
                _tracks.update { current ->
                    (importedTracks + current).distinctBy { it.uri }
                }
            }
            added
        }
    }

    override suspend fun removeImportedTrack(mediaId: Long): Boolean = withContext(Dispatchers.IO) {
        val removed = importedTracks.removeAll { it.mediaId == mediaId }
        if (!removed) return@withContext false
        persistImportedTracks()
        _tracks.update { list -> list.filterNot { it.mediaId == mediaId } }
        _favorites.update { it - mediaId }
        prefs.edit()
            .putStringSet(KEY_FAVORITES, _favorites.value.map { it.toString() }.toSet())
            .apply()
        true
    }

    override suspend fun setFavorite(mediaId: Long, favorite: Boolean) {
        val updated = _favorites.value.let { if (favorite) it + mediaId else it - mediaId }
        _favorites.value = updated
        prefs.edit()
            .putStringSet(KEY_FAVORITES, updated.map { it.toString() }.toSet())
            .apply()
    }

    override suspend fun createPlaylist(name: String): Long {
        val id = (_playlists.value.maxOfOrNull { it.id } ?: 0L) + 1L
        _playlists.update { it + Playlist(id = id, name = name) }
        persistPlaylists()
        return id
    }

    override suspend fun addToPlaylist(playlistId: Long, mediaId: Long) {
        _playlists.update { list ->
            list.map { if (it.id == playlistId) it.copy(trackCount = it.trackCount + 1) else it }
        }
        persistPlaylists()
    }

    override suspend fun removeFromPlaylist(playlistId: Long, mediaId: Long) {
        _playlists.update { list ->
            list.map {
                if (it.id == playlistId) it.copy(trackCount = (it.trackCount - 1).coerceAtLeast(0)) else it
            }
        }
        persistPlaylists()
    }

    // ---- 元数据读取 ----

    private fun readTrackMeta(uri: Uri): Track? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?: uri.lastPathSegment
                ?: "未命名音频"
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            Track(
                mediaId = nextImportedId(uri),
                uri = uri.toString(),
                title = title,
                artist = artist,
                album = album,
                durationMs = duration
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * 导入歌曲的 id：基于 URI 哈希生成，稳定且不与 MediaStore 的正数 id 冲突；
     * 同一批导入也不会因为时间相同而撞号。
     */
    private fun nextImportedId(uri: Uri): Long {
        var id = -IMPORTED_ID_BASE - (uri.toString().hashCode().toLong() and 0xFFFF_FFFFL)
        while (importedTracks.any { it.mediaId == id }) id -= 1
        return id
    }

    // ---- 持久化 ----

    private fun loadFavorites(): Set<Long> =
        prefs.getStringSet(KEY_FAVORITES, emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    private fun loadImportedTracks(): List<Track> {
        val raw = prefs.getString(KEY_IMPORTED, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                Track(
                    mediaId = obj.getLong("mediaId"),
                    uri = obj.getString("uri"),
                    title = obj.optString("title", "未命名音频"),
                    artist = obj.optString("artist").takeIf { it.isNotBlank() && it != "null" },
                    album = obj.optString("album").takeIf { it.isNotBlank() && it != "null" },
                    durationMs = obj.optLong("durationMs", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistImportedTracks() {
        val array = JSONArray()
        importedTracks.forEach { track ->
            array.put(
                JSONObject().apply {
                    put("mediaId", track.mediaId)
                    put("uri", track.uri)
                    put("title", track.title)
                    put("artist", track.artist)
                    put("album", track.album)
                    put("durationMs", track.durationMs)
                }
            )
        }
        prefs.edit().putString(KEY_IMPORTED, array.toString()).apply()
    }

    private fun loadPlaylists(): List<Playlist> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                Playlist(
                    id = obj.getLong("id"),
                    name = obj.getString("name"),
                    trackCount = obj.optInt("trackCount", 0)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistPlaylists() {
        val array = JSONArray()
        _playlists.value.forEach { playlist ->
            array.put(
                JSONObject().apply {
                    put("id", playlist.id)
                    put("name", playlist.name)
                    put("trackCount", playlist.trackCount)
                }
            )
        }
        prefs.edit().putString(KEY_PLAYLISTS, array.toString()).apply()
    }

    private companion object {
        const val IMPORTED_ID_BASE = 10_000L
        const val PREFS_NAME = "echo_library"
        const val KEY_FAVORITES = "favorites"
        const val KEY_IMPORTED = "imported_tracks"
        const val KEY_PLAYLISTS = "playlists"
    }
}
