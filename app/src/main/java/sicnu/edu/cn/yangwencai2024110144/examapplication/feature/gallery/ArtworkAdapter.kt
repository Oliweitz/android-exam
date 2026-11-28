package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.gallery

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.ItemArtworkBinding
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork
import java.io.File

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
            val file = File(filesDir, artwork.thumbPath)
            binding.itemImage.setImageBitmap(
                if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
            )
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
