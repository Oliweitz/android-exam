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
 *
 * 使用约定：
 * - 所有函数无状态、无分配，可放心在 60Hz 帧循环里逐帧调用；
 * - 颜色统一使用 Android 的 ARGB Int，透明度在最高 8 位；
 * - 归一化参数统一约定为 0..1，越界输入由函数自行夹取或由调用方保证。
 */
object RenderMath {

    /** 把输入夹到 0..1；NaN 直接当作 0，避免坏数据把画布画成空白或让 shader 输出 NaN。 */
    fun clamp01(value: Float): Float =
        if (value.isNaN()) 0f else value.coerceIn(0f, 1f)

    /** 线性插值：t=0 返回 [from]，t=1 返回 [to]。不夹取 t，保留外插能力。 */
    fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t

    /**
     * smoothstep：3t²-2t³。
     * 首尾一阶导数为 0，用于淡入淡出、遮罩边缘等需要“起步/收尾都柔和”的过渡。
     */
    fun smoothStep(t: Float): Float {
        val x = clamp01(t)
        return x * x * (3f - 2f * x)
    }

    /**
     * cubic ease-in-out：前半程加速、后半程减速。
     * 画风切换（320ms）与配色过渡（300ms）用它，让过渡看起来有“缓动”而不是匀速。
     */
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
     *
     * 实现用 `1 - e^(-dt/tau)` 求本帧应补上的比例，因此 30fps 与 60fps
     * 下的手感一致；dt 为 0（暂停/冻结）时保持原值。
     */
    fun approach(current: Float, target: Float, tauSec: Float, dtSec: Float): Float {
        if (dtSec <= 0f) return current
        if (tauSec <= 0.0001f) return target
        val k = 1f - exp(-dtSec / tauSec)
        return current + (target - current) * clamp01(k)
    }

    /** 取小数部分（value - floor(value)），用于把相位/时间映射到 0..1。 */
    fun fract(value: Float): Float = value - floor(value)

    /**
     * 确定性 0..1 伪随机；固定种子即可复现同一帧的粒子分布。
     *
     * 粒子池用“索引 + 变体”作为种子，而不是 Random 对象：
     * 不分配、不依赖调用顺序，因此截图/海报的视觉基线可以稳定复现。
     */
    fun hash01(seed: Int): Float {
        var x = seed
        x = x xor (x ushr 16)
        x *= 0x7feb352d
        x = x xor (x ushr 15)
        x *= 0x846ca68b.toInt()
        x = x xor (x ushr 16)
        return (x ushr 8) / 16_777_216f
    }

    /**
     * 按通道插值两个 ARGB 颜色。
     * 逐通道舍入并夹取到 0..255，避免长过渡中出现色阶漂移或溢出。
     */
    fun lerpArgb(from: Int, to: Int, t: Float): Int {
        val f = clamp01(t)
        val a = lerpChannel(from ushr 24 and 0xFF, to ushr 24 and 0xFF, f)
        val r = lerpChannel(from ushr 16 and 0xFF, to ushr 16 and 0xFF, f)
        val g = lerpChannel(from ushr 8 and 0xFF, to ushr 8 and 0xFF, f)
        val b = lerpChannel(from and 0xFF, to and 0xFF, f)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** 单通道插值：+0.5f 是为了四舍五入而不是截断，结果夹在 0..255。 */
    private fun lerpChannel(a: Int, b: Int, t: Float): Int =
        (a + (b - a) * t + 0.5f).toInt().coerceIn(0, 255)

    /** 用 0..1 的 alpha 替换颜色的透明度，保留 RGB；用于光晕/填充等逐帧透明度变化。 */
    fun withAlpha(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or
            ((clamp01(alpha) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24)

    /** 取红色通道并归一化到 0..1，给 shader uniform 用。 */
    fun red(color: Int): Float = (color ushr 16 and 0xFF) / 255f

    /** 取绿色通道并归一化到 0..1。 */
    fun green(color: Int): Float = (color ushr 8 and 0xFF) / 255f

    /** 取蓝色通道并归一化到 0..1。 */
    fun blue(color: Int): Float = (color and 0xFF) / 255f

    /** WCAG 相对亮度：先把 sRGB 通道线性化，再按人眼敏感度加权求和。 */
    fun relativeLuminance(color: Int): Float {
        val r = linearize(red(color))
        val g = linearize(green(color))
        val b = linearize(blue(color))
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    /** sRGB 传递函数：低亮度段是线性，其余是 2.4 次幂，用于把显示值还原成物理亮度。 */
    private fun linearize(channel: Float): Float =
        if (channel <= 0.04045f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)

    /**
     * WCAG 对比度：(L亮 + 0.05) / (L暗 + 0.05)。
     * 单测用它保证五套配色在深色画布上仍然可读（主线 ≥4，强调色 ≥3）。
     */
    fun contrastRatio(foreground: Int, background: Int): Float {
        val a = relativeLuminance(foreground)
        val b = relativeLuminance(background)
        val lighter = max(a, b)
        val darker = min(a, b)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
