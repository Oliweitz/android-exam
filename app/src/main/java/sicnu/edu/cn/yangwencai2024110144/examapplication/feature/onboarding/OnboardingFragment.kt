package sicnu.edu.cn.yangwencai2024110144.examapplication.feature.onboarding

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import sicnu.edu.cn.yangwencai2024110144.examapplication.R
import sicnu.edu.cn.yangwencai2024110144.examapplication.app.container
import sicnu.edu.cn.yangwencai2024110144.examapplication.databinding.FragmentOnboardingBinding

/**
 * 首次启动引导：解释画布手势、作品闭环与录音权限用途。
 * 已完成的用户直接进入声场，避免二次打扰。
 */
class OnboardingFragment : Fragment() {

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = requireNotNull(_binding)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOnboardingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (container.settings.settings.value.onboardingCompleted) {
            // 已完成引导：等视图挂载后再跳转，避免在 Fragment 事务执行中导航
            binding.root.post { if (isAdded) goToStage() }
            return
        }
        binding.btnOnboardingStart.setOnClickListener {
            container.settings.setOnboardingCompleted(true)
            goToStage()
        }
    }

    /** 引导完成或已完成引导都落到声场；popUpTo 清掉引导页，返回键不会退回。 */
    private fun goToStage() {
        findNavController().navigate(R.id.action_onboarding_to_stage)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
