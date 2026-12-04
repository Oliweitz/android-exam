package sicnu.edu.cn.yangwencai2024110144.examapplication.core.audio

/**
 * 音频格式兼容工具。
 *
 * 背景：Android 各家文件管理器对 OGG 的 MIME 标注并不统一，
 * 既可能写成 `audio/ogg`，也可能写成 `application/ogg`（甚至 `audio/x-ogg`）。
 * 文件选择器只按 `audio` 通配类型过滤时，被标成 `application/ogg` 的文件会直接不可见；
 * 另外部分设备上 [android.media.MediaMetadataRetriever] 读不出 Ogg/Opus 的标签，
 * 会让导入看起来“选了文件却什么都没发生”。
 *
 * 这里集中维护 MIME 别名与文件名兜底逻辑，后续新增格式只需改这一处。
 */
object AudioFormats {

    /** OGG 容器（Vorbis / Opus / Speex）在 Android 上可能出现的 MIME 别名。 */
    private val OGG_MIME_TYPES = setOf(
        "audio/ogg",
        "application/ogg",
        "audio/x-ogg",
        "application/x-ogg",
        "audio/vorbis",
        "audio/opus",
        "audio/x-opus+ogg"
    )

    /** OGG 家族常见扩展名（含 Opus 常用的 .opus、Speex 的 .spx）。 */
    private val OGG_EXTENSIONS = setOf("ogg", "oga", "opus", "spx")

    /**
     * 文件选择器接受的 MIME 类型。
     *
     * `audio` 通配类型已覆盖绝大多数音频；单独列出 OGG 别名，是为了兼容把它标成
     * `application/ogg` 的应用（不少网盘、文件管理器会这样标）。
     */
    val PICKER_MIME_TYPES: Array<String> = arrayOf(
        "audio/*",
        "audio/ogg",
        "application/ogg",
        "audio/x-ogg",
        "application/x-ogg"
    )

    /** 按 MIME 或扩展名判断是否属于 OGG 家族。 */
    fun isOgg(displayName: String?, mimeType: String?): Boolean {
        val mime = mimeType?.trim()?.lowercase()
        if (mime != null && mime in OGG_MIME_TYPES) return true

        val extension = displayName
            ?.substringAfterLast('.', missingDelimiterValue = "")
            ?.trim()
            ?.lowercase()
            .orEmpty()
        return extension in OGG_EXTENSIONS
    }

    /**
     * 从文件名（或 SAF 的 display name）推导展示标题：去掉最后一个扩展名。
     * 没有扩展名时原样返回；空名字返回 null，由调用方决定兜底文案。
     */
    fun titleFromName(name: String?): String? {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val dot = trimmed.lastIndexOf('.')
        val stem = if (dot > 0) trimmed.substring(0, dot) else trimmed
        return stem.trim().ifEmpty { null }
    }
}
