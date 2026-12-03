package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.LibraryRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Playlist
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/**
 * 假曲库：提供内置演示曲与若干首假歌曲，保证无音乐权限也能演示。
 * 真扫描由侍家豪（A）提供，持久化由罗政（C）提供。
 */
class FakeLibraryRepository : LibraryRepository {

    private val _tracks = MutableStateFlow(seedTracks())
    private val _favorites = MutableStateFlow(setOf(102L, 105L))
    private val _playlistTracks = MutableStateFlow(
        mapOf(
            1L to listOf(103L, 102L, 105L),
            2L to listOf(101L, 106L)
        )
    )
    private val _playlists = MutableStateFlow(
        listOf(
            Playlist(id = 1L, name = "夜行", trackCount = 3),
            Playlist(id = 2L, name = "专注", trackCount = 2)
        )
    )

    override fun observeFavorites(): Flow<List<Track>> =
        combine(_tracks, _favorites) { tracks, favorites ->
            tracks.filter { it.mediaId in favorites }
        }

    override fun observePlaylists(): Flow<List<Playlist>> = _playlists.asStateFlow()

    override fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        combine(_tracks, _playlistTracks) { tracks, membership ->
            val byId = tracks.associateBy { it.mediaId }
            membership[playlistId].orEmpty().mapNotNull { byId[it] }
        }

    override suspend fun refreshLibrary(): Result<List<Track>> = withContext(Dispatchers.IO) {
        delay(SCAN_DELAY_MS)
        Result.success(_tracks.value)
    }

    override suspend fun importTracks(uris: List<Uri>): Result<Int> {
        var added = 0
        uris.forEach { uri ->
            val key = uri.toString()
            if (_tracks.value.any { it.uri == key }) return@forEach
            _tracks.update { list ->
                list + Track(
                    mediaId = -System.currentTimeMillis(),
                    uri = key,
                    title = uri.lastPathSegment ?: "导入音频",
                    artist = null,
                    album = null,
                    durationMs = 0L
                )
            }
            added++
        }
        return Result.success(added)
    }

    override suspend fun removeImportedTrack(mediaId: Long): Boolean {
        val before = _tracks.value
        _tracks.update { list -> list.filterNot { it.mediaId == mediaId } }
        _favorites.update { it - mediaId }
        _playlistTracks.update { map ->
            map.mapValues { (_, ids) -> ids.filterNot { it == mediaId } }
        }
        _playlists.update { list ->
            list.map { playlist ->
                playlist.copy(trackCount = _playlistTracks.value[playlist.id].orEmpty().size)
            }
        }
        return _tracks.value.size != before.size
    }

    override suspend fun setFavorite(mediaId: Long, favorite: Boolean) {
        _favorites.update { current ->
            if (favorite) current + mediaId else current - mediaId
        }
    }

    override suspend fun createPlaylist(name: String): Long {
        val id = (_playlists.value.maxOfOrNull { it.id } ?: 0L) + 1L
        _playlists.update { it + Playlist(id = id, name = name) }
        _playlistTracks.update { it + (id to emptyList()) }
        return id
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        _playlists.update { list -> list.filterNot { it.id == playlistId } }
        _playlistTracks.update { it - playlistId }
    }

    override suspend fun addToPlaylist(playlistId: Long, mediaId: Long) {
        if (mediaId in _playlistTracks.value[playlistId].orEmpty()) return
        _playlistTracks.update { map ->
            val ids = map[playlistId].orEmpty()
            if (mediaId in ids) map else map + (playlistId to (ids + mediaId))
        }
        syncPlaylistCount(playlistId)
    }

    override suspend fun removeFromPlaylist(playlistId: Long, mediaId: Long) {
        if (mediaId !in _playlistTracks.value[playlistId].orEmpty()) return
        _playlistTracks.update { map ->
            map + (playlistId to map[playlistId].orEmpty().filterNot { it == mediaId })
        }
        syncPlaylistCount(playlistId)
    }

    private fun syncPlaylistCount(playlistId: Long) {
        val count = _playlistTracks.value[playlistId].orEmpty().size
        _playlists.update { list ->
            list.map { if (it.id == playlistId) it.copy(trackCount = count) else it }
        }
    }

    private fun seedTracks(): List<Track> = listOf(
        Track(
            mediaId = Track.DEMO_MEDIA_ID,
            uri = "asset:///demo_night_sail.mp3",
            title = "夜航（内置演示曲）",
            artist = "EchoCanvas 团队",
            album = "演示素材",
            durationMs = 30_000L
        ),
        Track(101L, "content://media/external/audio/media/101", "把风画成线", "林间电台", "声场练习", 214_000L),
        Track(102L, "content://media/external/audio/media/102", "低频山脊", "远山合唱团", "山与海", 198_000L),
        Track(103L, "content://media/external/audio/media/103", "星尘回响", "夜行列车", "星图", 245_000L),
        Track(104L, "content://media/external/audio/media/104", "环形的海", "潮汐", "蓝", 187_000L),
        Track(105L, "content://media/external/audio/media/105", "雨后霓虹", "城市切片", "街角", 231_000L),
        Track(106L, "content://media/external/audio/media/106", "留白", "无声画室", "呼吸", 176_000L)
    )

    private companion object {
        const val SCAN_DELAY_MS = 350L
    }
}
