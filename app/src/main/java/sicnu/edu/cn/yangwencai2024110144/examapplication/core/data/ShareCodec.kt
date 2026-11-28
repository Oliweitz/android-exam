package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data

import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset

/** 预设分享码编解码；必须做版本、校验和与参数夹取。实现由罗政（C）提供。 */
interface ShareCodec {
    fun encodePreset(preset: VisualPreset): String
    fun decodePreset(code: String): Result<VisualPreset>
}
