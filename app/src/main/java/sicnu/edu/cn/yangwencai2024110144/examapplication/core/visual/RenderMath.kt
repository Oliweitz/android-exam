package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 视觉引擎共用的纯 Kotlin 数学工具。
 *
 * 刻意不依赖 Android 类，便于 JVM 单测直接验证：缓动、颜色插值、对比度、
 * 确定性伪随机（保证视觉基线可复现）与帧率无关的平滑。
 */
object RenderMath {

    fun clamp01(value: Float): Float =
        if (value.isNaN()) 0f else value.coerceIn(0f, 1f)

    fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t

    fun smoothStep(t: Float): Float {
        val x = clamp01(t)
        return x * x * (3f - 2f * x)
    }

    fun easeInOutCubic(t: Float): Float {
        val x = clamp01(t)
        return if (x < 0.5f) {
            4f * x * x * x
        } else {
            1f - (-2f * x + 2f).pow(3) / 2f
        }
    }

    /**
     * 指数趋近：与帧率无关的 attack/release 平滑。
     * [tauSec] 越小越跟手，越大越平滑。
     */
    fun approach(current: Float, target: Float, tauSec: Float, dtSec: Float): Float {
        if (dtSec <= 0f) return current
        if (tauSec <= 0.0001f) return target
        val k = 1f - exp(-dtSec / tauSec)
        return current + (target - current) * clamp01(k)
    }

    fun fract(value: Float): Float = value - floor(value)

    /** 确定性 0..1 伪随机；固定种子即可复现同一帧的粒子分布。 */
    fun hash01(seed: Int): Float {
        var x = seed
        x = x xor (x ushr 16)
        x *= 0x7feb352d
        x = x xor (x ushr 15)
        x *= 0x846ca68b.toInt()
        x = x xor (x ushr 16)
        return (x ushr 8) / 16_777_216f
    }

    fun lerpArgb(from: Int, to: Int, t: Float): Int {
        val f = clamp01(t)
        val a = lerpChannel(from ushr 24 and 0xFF, to ushr 24 and 0xFF, f)
        val r = lerpChannel(from ushr 16 and 0xFF, to ushr 16 and 0xFF, f)
        val g = lerpChannel(from ushr 8 and 0xFF, to ushr 8 and 0xFF, f)
        val b = lerpChannel(from and 0xFF, to and 0xFF, f)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun lerpChannel(a: Int, b: Int, t: Float): Int =
        (a + (b - a) * t + 0.5f).toInt().coerceIn(0, 255)

    fun withAlpha(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or
            ((clamp01(alpha) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24)

    fun red(color: Int): Float = (color ushr 16 and 0xFF) / 255f

    fun green(color: Int): Float = (color ushr 8 and 0xFF) / 255f

    fun blue(color: Int): Float = (color and 0xFF) / 255f

    fun relativeLuminance(color: Int): Float {
        val r = linearize(red(color))
        val g = linearize(green(color))
        val b = linearize(blue(color))
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun linearize(channel: Float): Float =
        if (channel <= 0.04045f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)

    /** WCAG 对比度，用于校验画布配色在深色底上的可读性。 */
    fun contrastRatio(foreground: Int, background: Int): Float {
        val a = relativeLuminance(foreground)
        val b = relativeLuminance(background)
        val lighter = max(a, b)
        val darker = min(a, b)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
