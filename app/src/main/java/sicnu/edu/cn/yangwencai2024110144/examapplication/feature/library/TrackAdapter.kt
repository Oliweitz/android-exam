package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.library

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.ItemTrackBinding

/**
 * 乐库列表适配器：展示曲目、时长与收藏态；长按仅对用户导入的歌曲生效（由页面判断）。
 */
class TrackAdapter(
    private val onClick: (LibraryItem) -> Unit,
    private val onFavoriteClick: (LibraryItem) -> Unit,
    private val onLongClick: (LibraryItem) -> Unit = {}
) : ListAdapter<LibraryItem, TrackAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemTrackBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class Holder(private val binding: ItemTrackBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: LibraryItem) {
            val context = binding.root.context
            binding.itemTitle.text = item.track.title
            val artist = item.track.artist ?: context.getString(R.string.app_name)
            binding.itemSubtitle.text = context.getString(
                R.string.library_duration,
                artist,
                formatDuration(item.track.durationMs)
            )
            binding.itemFavorite.setImageResource(
                if (item.favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border
            )
            binding.itemFavorite.contentDescription = context.getString(
                if (item.favorite) R.string.library_favorite_remove else R.string.library_favorite_add
            )
            binding.itemFavorite.imageTintList = context.getColorStateList(
                if (item.favorite) R.color.primary else R.color.on_surface_variant
            )
            binding.root.setOnClickListener { onClick(item) }
            binding.root.setOnLongClickListener {
                onLongClick(item)
                true
            }
            binding.itemFavorite.setOnClickListener { onFavoriteClick(item) }
        }

        private fun formatDuration(durationMs: Long): String {
            val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
            return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
        }
    }

    private object Diff : DiffUtil.ItemCallback<LibraryItem>() {
        override fun areItemsTheSame(oldItem: LibraryItem, newItem: LibraryItem): Boolean =
            oldItem.track.mediaId == newItem.track.mediaId

        override fun areContentsTheSame(oldItem: LibraryItem, newItem: LibraryItem): Boolean =
            oldItem == newItem
    }
}
