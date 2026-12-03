package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.gallery

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors

/**
 * 作品缩略图/详情图的异步解码器：固定线程池 + LRU 缓存，避免在 RecyclerView 绑定或
 * 详情页主线程里直接 decodeFile 造成掉帧与抖动。
 */
class ThumbnailLoader {

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val executor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun load(imageView: ImageView, file: File, targetWidth: Int = DEFAULT_TARGET_WIDTH) {
        val key = file.absolutePath
        imageView.tag = key
        cache.get(key)?.let { cached ->
            imageView.setImageBitmap(cached)
            return
        }
        imageView.setImageDrawable(null)
        executor.execute {
            val bitmap = decodeSampled(file, targetWidth)
            if (bitmap != null) cache.put(key, bitmap)
            mainHandler.post {
                if (imageView.tag == key) imageView.setImageBitmap(bitmap)
            }
        }
    }

    companion object {
        private const val MAX_CACHE_BYTES = 16 * 1024 * 1024
        private const val DEFAULT_TARGET_WIDTH = 480

        @Volatile
        private var instance: ThumbnailLoader? = null

        fun get(): ThumbnailLoader = instance
            ?: synchronized(this) {
                instance ?: ThumbnailLoader().also { instance = it }
            }

        private fun decodeSampled(file: File, targetWidth: Int): Bitmap? {
            if (!file.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= targetWidth) {
                sampleSize *= 2
            }
            return BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            )
        }
    }
}
