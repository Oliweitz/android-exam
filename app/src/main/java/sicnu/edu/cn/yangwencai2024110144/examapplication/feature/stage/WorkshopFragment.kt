package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.stage

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentWorkshopBinding

/** 创作工坊占位页，正式内容由杨文才（B）负责。 */
class WorkshopFragment : Fragment() {

    private var _binding: FragmentWorkshopBinding? = null
    private val binding get() = requireNotNull(_binding)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWorkshopBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val presetId = arguments?.getString("presetId")
        binding.workshopPreset.isVisible = presetId != null
        if (presetId != null) {
            binding.workshopPreset.text = getString(R.string.workshop_preset_id, presetId)
        }
        binding.btnWorkshopBack.setOnClickListener { findNavController().navigateUp() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
