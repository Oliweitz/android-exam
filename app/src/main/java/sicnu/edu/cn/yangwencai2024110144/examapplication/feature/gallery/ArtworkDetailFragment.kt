package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.gallery

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.Artwork
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentArtworkDetailBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 作品详情（深链 echocanvas://artwork/{id} 的落点）：分享、收藏、删除闭环。
 * 持久化仓储由 C 提供，页面只依赖 ArtworkRepository 契约。
 */
class ArtworkDetailFragment : Fragment() {

    private var _binding: FragmentArtworkDetailBinding? = null
    private val binding get() = requireNotNull(_binding)

    private val artworkId: Long by lazy { arguments?.getLong("artworkId") ?: -1L }
    private var currentArtwork: Artwork? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentArtworkDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupActions()
        observeArtwork()
    }

    /** 分享/收藏/删除都走 ArtworkRepository；删除前二次确认，成功后返回列表。 */
    private fun setupActions() {
        binding.btnDetailShare.setOnClickListener {
            currentArtwork?.let { startActivity(container.artworks.buildShareIntent(it)) }
        }
        binding.btnDetailFavorite.setOnClickListener {
            val artwork = currentArtwork ?: return@setOnClickListener
            viewLifecycleOwner.lifecycleScope.launch {
                container.artworks.setFavorite(artwork.id, !artwork.favorite)
            }
        }
        binding.btnDetailDelete.setOnClickListener {
            val artwork = currentArtwork ?: return@setOnClickListener
            AlertDialog.Builder(requireContext())
                .setMessage(R.string.gallery_delete_confirm)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.gallery_delete) { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        container.artworks.delete(artwork.id)
                        Snackbar.make(binding.root, R.string.gallery_deleted, Snackbar.LENGTH_SHORT).show()
                        findNavController().navigateUp()
                    }
                }
                .show()
        }
    }

    private fun observeArtwork() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.artworks.observeAll().collect { list ->
                    render(list.firstOrNull { it.id == artworkId })
                }
            }
        }
    }

    private fun render(artwork: Artwork?) {
        currentArtwork = artwork
        binding.detailMissing.isVisible = artwork == null
        binding.detailActions.isVisible = artwork != null
        binding.detailImage.isVisible = artwork != null
        binding.detailTitle.isVisible = artwork != null
        binding.detailMeta.isVisible = artwork != null
        if (artwork == null) return

        binding.detailTitle.text = artwork.title
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(Date(artwork.capturedAt))
        binding.detailMeta.text = getString(
            R.string.gallery_captured_at,
            "${artwork.params.style.label} · ${artwork.params.palette.label}",
            date
        )
        binding.btnDetailFavorite.setText(
            if (artwork.favorite) R.string.library_favorite_remove else R.string.gallery_favorite
        )
        // 详情图按 1080px 目标宽度采样，避免整张原图进入内存。
        val file = File(requireContext().filesDir, artwork.imagePath)
        ThumbnailLoader.get().load(binding.detailImage, file, DETAIL_TARGET_WIDTH)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val DETAIL_TARGET_WIDTH = 1080
    }
}
