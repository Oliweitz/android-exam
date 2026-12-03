package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.gallery

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.ItemArtworkBinding
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork
import java.io.File

/**
 * 作品网格适配器：只负责展示与点击回调；缩略图走 ThumbnailLoader 异步解码。
 */
class ArtworkAdapter(
    private val filesDir: File,
    private val onClick: (Artwork) -> Unit
) : ListAdapter<Artwork, ArtworkAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemArtworkBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class Holder(private val binding: ItemArtworkBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(artwork: Artwork) {
            binding.itemTitle.text = artwork.title
            // thumbPath 是相对 filesDir 的路径，不能直接当绝对路径用。
            val file = File(filesDir, artwork.thumbPath)
            ThumbnailLoader.get().load(binding.itemImage, file)
            binding.root.contentDescription = artwork.title
            binding.root.setOnClickListener { onClick(artwork) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<Artwork>() {
        override fun areItemsTheSame(oldItem: Artwork, newItem: Artwork): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Artwork, newItem: Artwork): Boolean =
            oldItem == newItem
    }
}
