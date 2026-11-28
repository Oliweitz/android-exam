package sicnu.edu.cn.yangwencai2024110144.examapplication.app

import androidx.fragment.app.Fragment

/** Fragment 侧统一取容器的入口，避免各页面重复强转。 */
val Fragment.container: AppContainer
    get() = (requireActivity().application as EchoCanvasApp).container
