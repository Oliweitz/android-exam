package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ArtworkRepository
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.CaptureMeta
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * 临时作品仓储：本地写 PNG/JPG + 内存索引。
 * 罗政（C）接入 Room、原子写入与 FileProvider 分享协议后替换。
 */
class FakeArtworkRepository(context: Context) : ArtworkRepository {

    private val appContext = context.applicationContext
    private val artworksDir = File(appContext.filesDir, "artworks").apply { mkdirs() }
    private val thumbsDir = File(appContext.filesDir, "thumbs").apply { mkdirs() }

    private val _artworks = MutableStateFlow(seedArtworks())

    override fun observeAll(): Flow<List<Artwork>> = _artworks.asStateFlow()

    override suspend fun capture(bitmap: Bitmap, meta: CaptureMeta): Artwork =
        withContext(Dispatchers.IO) {
            val id = System.currentTimeMillis()
            val imageName = "art_$id.png"
            val thumbName = "thumb_$id.jpg"

            File(artworksDir, imageName).outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val thumbHeight = (THUMB_WIDTH * bitmap.height / bitmap.width.toFloat()).toInt()
            val thumb = Bitmap.createScaledBitmap(bitmap, THUMB_WIDTH, thumbHeight, true)
            File(thumbsDir, thumbName).outputStream().use { out ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (thumb !== bitmap) thumb.recycle()

            val artwork = Artwork(
                id = id,
                title = meta.title,
                imagePath = "artworks/$imageName",
                thumbPath = "thumbs/$thumbName",
                params = meta.params,
                presetId = meta.presetId,
                trackMediaId = meta.track?.mediaId,
                trackTitle = meta.track?.title,
                trackArtist = meta.track?.artist,
                positionMs = meta.positionMs,
                capturedAt = System.currentTimeMillis()
            )
            _artworks.update { listOf(artwork) + it }
            artwork
        }

    override suspend fun setFavorite(id: Long, favorite: Boolean) {
        _artworks.update { list ->
            list.map { if (it.id == id) it.copy(favorite = favorite) else it }
        }
    }

    override suspend fun delete(id: Long) {
        withContext(Dispatchers.IO) {
            val artwork = _artworks.value.firstOrNull { it.id == id } ?: return@withContext
            File(appContext.filesDir, artwork.imagePath).delete()
            File(appContext.filesDir, artwork.thumbPath).delete()
            artwork.audioPath?.let { File(appContext.filesDir, it).delete() }
            _artworks.update { list -> list.filterNot { it.id == id } }
        }
    }

    override fun buildShareIntent(artwork: Artwork): Intent {
        val file = File(appContext.filesDir, artwork.imagePath)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_SUBJECT, artwork.title)
            putExtra(Intent.EXTRA_TEXT, "#声绘 EchoCanvas · ${artwork.title}")
            if (file.exists()) {
                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    file
                )
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return Intent.createChooser(send, "分享作品")
    }

    /** 种子作品：固定 id 与元数据，文件缺失时重新生成，保证全新安装也能演示。 */
    private fun seedArtworks(): List<Artwork> {
        val specs = listOf(
            SeedSpec(
                id = 9001L,
                title = "星尘回响",
                params = VisualParams(
                    style = VisualStyle.PARTICLE_NEBULA,
                    palette = PaletteId.OCEAN,
                    density = 0.72f
                ),
                colors = intArrayOf(0xFF06131C.toInt(), 0xFF0E4F5C.toInt(), 0xFF38E1C8.toInt())
            ),
            SeedSpec(
                id = 9002L,
                title = "雨夜霓虹",
                params = VisualParams(
                    style = VisualStyle.BREATHING_LINE,
                    palette = PaletteId.NEON,
                    glow = 0.8f
                ),
                colors = intArrayOf(0xFF0B0710.toInt(), 0xFF3A0F5E.toInt(), 0xFFFF4FA3.toInt())
            )
        )
        return specs.map { spec ->
            val imageName = "seed_${spec.id}.png"
            val thumbName = "seed_${spec.id}.jpg"
            val imageFile = File(artworksDir, imageName)
            val thumbFile = File(thumbsDir, thumbName)
            if (!imageFile.exists() || !thumbFile.exists()) {
                writeSeedImage(spec, imageFile, thumbFile)
            }
            Artwork(
                id = spec.id,
                title = spec.title,
                imagePath = "artworks/$imageName",
                thumbPath = "thumbs/$thumbName",
                params = spec.params,
                capturedAt = System.currentTimeMillis() - spec.id * 1000L
            )
        }
    }

    private fun writeSeedImage(spec: SeedSpec, imageFile: File, thumbFile: File) {
        val width = 480
        val height = 854
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val background = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                spec.colors, null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            alpha = 190
            setShadowLayer(18f, 0f, 0f, spec.colors.last())
        }
        repeat(3) { ring ->
            val path = Path()
            for (x in 0..width step 4) {
                val progress = x / width.toFloat()
                val y = height * (0.45f + ring * 0.08f) +
                    sin((progress * 6f + ring * 1.3f) * PI).toFloat() * height * 0.10f
                if (x == 0) path.moveTo(x.toFloat(), y) else path.lineTo(x.toFloat(), y)
            }
            canvas.drawPath(path, linePaint)
        }

        imageFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
        val thumb = Bitmap.createScaledBitmap(bitmap, THUMB_WIDTH, height * THUMB_WIDTH / width, true)
        thumbFile.outputStream().use { thumb.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        thumb.recycle()
        bitmap.recycle()
    }

    private data class SeedSpec(
        val id: Long,
        val title: String,
        val params: VisualParams,
        val colors: IntArray
    )

    private companion object {
        const val THUMB_WIDTH = 360
    }
}
