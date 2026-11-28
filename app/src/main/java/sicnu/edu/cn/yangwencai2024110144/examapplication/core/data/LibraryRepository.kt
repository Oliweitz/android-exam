package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import kotlinx.coroutines.flow.Flow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Playlist
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/** 曲库与收藏/歌单契约。实现由罗政（C）提供，扫描由侍家豪（A）提供。 */
interface LibraryRepository {
    fun observeFavorites(): Flow<List<Track>>
    fun observePlaylists(): Flow<List<Playlist>>
    suspend fun refreshLibrary(): Result<List<Track>>
    suspend fun setFavorite(mediaId: Long, favorite: Boolean)
    suspend fun createPlaylist(name: String): Long
    suspend fun addToPlaylist(playlistId: Long, mediaId: Long)
    suspend fun removeFromPlaylist(playlistId: Long, mediaId: Long)
}
