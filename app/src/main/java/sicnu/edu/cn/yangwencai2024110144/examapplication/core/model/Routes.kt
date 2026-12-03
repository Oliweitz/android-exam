package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/**
 * 导航路由常量，供深链与页面跳转复用。
 * 深链格式 echocanvas://artwork/{id}，需与 nav_main.xml 的 deepLink 声明保持一致。
 */
object Routes {
    const val SCHEME = "echocanvas"

    const val STAGE = "stage"
    const val LIBRARY = "library"
    const val GALLERY = "gallery"
    const val SETTINGS = "settings"
    const val WORKSHOP = "workshop?presetId={presetId}"
    const val ARTWORK = "artwork/{artworkId}"

    const val ARG_PRESET_ID = "presetId"
    const val ARG_ARTWORK_ID = "artworkId"

    fun artworkDeepLink(id: Long) = "$SCHEME://artwork/$id"
}
