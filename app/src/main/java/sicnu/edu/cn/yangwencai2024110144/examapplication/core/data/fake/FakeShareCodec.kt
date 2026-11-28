package sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.fake

import android.util.Base64
import org.json.JSONObject
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.data.ShareCodec
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.PaletteId
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualParams
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualPreset
import sicnu.edu.cn.yangwencai2024110144.examapplication.core.model.VisualStyle

/**
 * 预设分享码 v1：Base64(版本|校验和|JSON)，解码时校验版本、校验和并夹取参数。
 * 正式协议由罗政（C）在 core/data 实现，这里先保证端到端可演示。
 */
class FakeShareCodec : ShareCodec {

    override fun encodePreset(preset: VisualPreset): String {
        val params = preset.params.clamped()
        val json = JSONObject().apply {
            put("name", preset.name)
            put("style", params.style.name)
            put("palette", params.palette.name)
            put("sensitivity", params.sensitivity.toDouble())
            put("smoothing", params.smoothing.toDouble())
            put("density", params.density.toDouble())
            put("glow", params.glow.toDouble())
            put("lineWidth", params.lineWidth.toDouble())
            put("motion", params.motion.toDouble())
        }.toString()
        val payload = "$VERSION|${checksum(json)}|$json"
        return Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    override fun decodePreset(code: String): Result<VisualPreset> = runCatching {
        val raw = String(Base64.decode(code.trim(), Base64.NO_WRAP), Charsets.UTF_8)
        val parts = raw.split('|', limit = 3)
        require(parts.size == 3) { "格式不正确" }
        require(parts[0] == VERSION) { "不支持的分享码版本" }
        require(parts[1].toInt() == checksum(parts[2])) { "校验失败" }

        val json = JSONObject(parts[2])
        val params = VisualParams(
            style = runCatching { VisualStyle.valueOf(json.getString("style")) }
                .getOrDefault(VisualStyle.BREATHING_LINE),
            palette = runCatching { PaletteId.valueOf(json.getString("palette")) }
                .getOrDefault(PaletteId.AURORA),
            sensitivity = json.optDouble("sensitivity", 0.55).toFloat(),
            smoothing = json.optDouble("smoothing", 0.65).toFloat(),
            density = json.optDouble("density", 0.50).toFloat(),
            glow = json.optDouble("glow", 0.60).toFloat(),
            lineWidth = json.optDouble("lineWidth", 0.50).toFloat(),
            motion = json.optDouble("motion", 0.70).toFloat()
        ).clamped()
        val now = System.currentTimeMillis()
        VisualPreset(
            id = "shared_$now",
            name = json.optString("name", "导入的预设"),
            params = params,
            builtIn = false,
            createdAt = now,
            updatedAt = now
        )
    }

    private fun checksum(payload: String): Int =
        payload.fold(0) { acc, ch -> (acc * 31 + ch.code) and 0xFFFF }

    private companion object {
        const val VERSION = "1"
    }
}
