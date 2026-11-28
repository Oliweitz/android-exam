package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import android.content.Intent
import android.graphics.Bitmap
import kotlinx.coroutines.flow.Flow
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.CaptureMeta

/** 作品仓储契约。实现由罗政（C）提供（原子落盘 + 缩略图 + Room 元数据）。 */
interface ArtworkRepository {
    fun observeAll(): Flow<List<Artwork>>
    suspend fun capture(bitmap: Bitmap, meta: CaptureMeta): Artwork
    suspend fun setFavorite(id: Long, favorite: Boolean)
    suspend fun delete(id: Long)
    fun buildShareIntent(artwork: Artwork): Intent
}
