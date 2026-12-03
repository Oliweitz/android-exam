package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Playlist
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Track

/** 曲库与收藏/歌单契约。实现由罗政（C）提供，扫描由侍家豪（A）提供。 */
interface LibraryRepository {
    fun observeFavorites(): Flow<List<Track>>
    fun observePlaylists(): Flow<List<Playlist>>

    /** 歌单内的歌曲，按加入顺序返回；歌曲被移出曲库后自动过滤。 */
    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>>

    suspend fun refreshLibrary(): Result<List<Track>>

    /** 把用户通过系统文件选择器选中的音频加入曲库，返回成功导入的数量。 */
    suspend fun importTracks(uris: List<Uri>): Result<Int>

    /** 从曲库移除用户导入的歌曲（不删除本地原文件），返回是否移除成功。 */
    suspend fun removeImportedTrack(mediaId: Long): Boolean

    suspend fun setFavorite(mediaId: Long, favorite: Boolean)

    /** 新建歌单并返回 id；名称重复时由界面层提示，仓储不做去重。 */
    suspend fun createPlaylist(name: String): Long
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addToPlaylist(playlistId: Long, mediaId: Long)
    suspend fun removeFromPlaylist(playlistId: Long, mediaId: Long)
}
