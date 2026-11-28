package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/**
 * 本地曲目。契约见 team-plan 第 6.1 节，字段变更需全员同步。
 */
data class Track(
    val mediaId: Long,
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val artworkUri: String? = null
) {
    companion object {
        /** 内置演示曲的固定 mediaId，保证无音乐权限时也能演示。 */
        const val DEMO_MEDIA_ID = -1L
    }
}
