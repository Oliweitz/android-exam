package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

/**
 * 海报排版需要的纯文本信息。由页面/ViewModel 准备，渲染层只负责排版，
 * 避免把资源字符串与日期格式耦合进画布代码。
 */
data class PosterSpec(
    val title: String,
    val subtitle: String,
    val meta: String,
    val footer: String
)

/** 视觉引擎的共享常量。 */
object VisualDefaults {
    val PARAMS = sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams()

    const val STYLE_MORPH_SEC = 0.32f
    const val PALETTE_MORPH_SEC = 0.30f

    const val POSTER_WIDTH = 1080
    const val POSTER_HEIGHT = 1920
}
