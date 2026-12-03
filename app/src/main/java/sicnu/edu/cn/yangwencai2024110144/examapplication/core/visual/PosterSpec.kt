package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

/**
 * 海报排版需要的纯文本信息。由页面/ViewModel 准备，渲染层只负责排版，
 * 避免把资源字符串与日期格式耦合进画布代码。
 *
 * 四个字段对应海报上的四行信息：主标题、副标题（画风/配色）、
 * 元信息（日期等）和页脚；具体字号与位置由 VisualizerView 统一决定。
 */
data class PosterSpec(
    val title: String,
    val subtitle: String,
    val meta: String,
    val footer: String
)

/**
 * 视觉引擎的共享常量。
 *
 * 动画时长集中在这里，保证“画风切换 320ms、配色切换 300ms”的契约
 * 不会散落在各个渲染器里；海报尺寸固定 1080×1920，方便分享与验收。
 */
object VisualDefaults {
    /** 默认视觉参数快照；不要在渲染过程中修改它（VisualParams 是不可变 data class）。 */
    val PARAMS = sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams()

    /** 画风切换时新旧 Renderer 的交叉淡入时长（秒）。 */
    const val STYLE_MORPH_SEC = 0.32f

    /** 配色切换的逐通道插值时长（秒）。 */
    const val PALETTE_MORPH_SEC = 0.30f

    /** 2K 竖版海报宽度（像素）。 */
    const val POSTER_WIDTH = 1080

    /** 2K 竖版海报高度（像素）。 */
    const val POSTER_HEIGHT = 1920
}
