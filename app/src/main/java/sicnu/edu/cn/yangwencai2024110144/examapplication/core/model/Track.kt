package sicnu.edu.cn.yangwencai2024110144.examapplication.core.model

/**
 * 本地曲目。契约见 team-plan 第 6.1 节，字段变更需全员同步。
 */
data class Track(
    /** >= 0 为 MediaStore 曲目；< 0 为内置演示曲或用户导入曲目。 */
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

        /** 随 APK 打包的无版权氛围曲，空曲库/未授权音乐时的兜底。 */
        fun demo(): Track = Track(
            mediaId = DEMO_MEDIA_ID,
            uri = "asset:///demo_night_sail.wav",
            title = "夜航 · 演示曲",
            artist = "EchoCanvas",
            album = "声绘内置演示",
            durationMs = 20_000L
        )
    }
}
