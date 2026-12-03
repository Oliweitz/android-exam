package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import kotlin.math.cos
import kotlin.math.sin

/**
 * 固定的粒子池（纯 Kotlin，可单测）：数组在构造时一次性分配，
 * 粒子生命周期内只复写数值，不在帧循环里创建对象。
 *
 * 坐标使用 0..1 归一化空间，渲染器再映射到画布尺寸，因此截图/海报
 * 用不同分辨率渲染时不会改变构图比例。
 */
class ParticlePool(val capacity: Int = DEFAULT_CAPACITY) {

    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val vx = FloatArray(capacity)
    val vy = FloatArray(capacity)
    val life = FloatArray(capacity)
    val maxLife = FloatArray(capacity)
    val size = FloatArray(capacity)

    private val phase = FloatArray(capacity)
    private var respawnCursor = 0
    private var burstCursor = 0
    private var lastBeatSequence = 0L
    private var timeSec = 0f

    var activeCount: Int = 0
        private set

    init {
        require(capacity > 0) { "ParticlePool capacity must be positive" }
    }

    fun setActiveCount(count: Int) {
        val target = count.coerceIn(0, capacity)
        if (target > activeCount) {
            for (i in activeCount until target) {
                if (life[i] <= 0f) spawn(i, i * 31 + 7)
            }
        }
        activeCount = target
    }

    fun update(
        dtSec: Float,
        motion: Float,
        level: Float,
        beatSequence: Long,
        reducedMotion: Boolean
    ) {
        val dt = dtSec.coerceIn(0f, 0.08f)
        timeSec += dt * (0.4f + motion.coerceIn(0f, 1f))
        val beat = beatSequence != lastBeatSequence
        lastBeatSequence = beatSequence
        if (beat && !reducedMotion && activeCount > 0) {
            burst(level)
        }
        if (reducedMotion || dt <= 0f) return

        val m = motion.coerceIn(0f, 1f)
        val drag = 0.985f + 0.012f * m
        for (i in 0 until activeCount) {
            val p = phase[i]
            val fx = (sin(y[i] * 8.6f + timeSec * 0.9f + p) * 0.05f +
                cos(y[i] * 3.7f - timeSec * 0.35f) * 0.03f) * m
            val fy = (cos(x[i] * 7.3f + timeSec * 0.7f + p) * 0.045f -
                sin(x[i] * 4.1f + timeSec * 0.27f) * 0.025f) * m
            vx[i] = (vx[i] + fx * dt) * drag
            vy[i] = (vy[i] + fy * dt) * drag
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            if (x[i] < -0.08f) x[i] = 1.08f
            if (x[i] > 1.08f) x[i] = -0.08f
            if (y[i] < -0.08f) y[i] = 1.08f
            if (y[i] > 1.08f) y[i] = -0.08f

            life[i] -= dt / maxLife[i].coerceAtLeast(0.1f)
            if (life[i] <= 0f) {
                respawnCursor = (respawnCursor + 1) % capacity
                spawn(i, i * 53 + respawnCursor * 17 + 11)
            }
        }
    }

    /** 节拍爆发：把一批粒子从画面中心向外抛出。 */
    fun burst(strength: Float) {
        if (activeCount <= 0) return
        val s = strength.coerceIn(0f, 1f)
        val count = (12 + s * 36f).toInt().coerceIn(8, activeCount)
        for (j in 0 until count) {
            val i = (burstCursor + j) % activeCount
            val angle = RenderMath.hash01(i * 7349 + j * 131 + 3) * TWO_PI
            val speed = 0.10f + 0.22f * s *
                (0.4f + RenderMath.hash01(i * 33 + j * 7 + 1) * 0.6f)
            x[i] = 0.5f + (RenderMath.hash01(i * 11 + j * 7 + 5) - 0.5f) * 0.10f
            y[i] = 0.46f + (RenderMath.hash01(i * 17 + j * 3 + 9) - 0.5f) * 0.10f
            vx[i] = cos(angle) * speed
            vy[i] = sin(angle) * speed * 1.15f
            maxLife[i] = 2.4f + RenderMath.hash01(i + j * 91 + 13) * 2.2f
            life[i] = 1f
        }
        burstCursor = (burstCursor + count) % activeCount
    }

    fun reset() {
        x.fill(0f)
        y.fill(0f)
        vx.fill(0f)
        vy.fill(0f)
        life.fill(0f)
        maxLife.fill(0f)
        size.fill(0f)
        phase.fill(0f)
        activeCount = 0
        respawnCursor = 0
        burstCursor = 0
        lastBeatSequence = 0L
        timeSec = 0f
    }

    private fun spawn(index: Int, variant: Int) {
        val h1 = RenderMath.hash01(variant * 92821 + 17)
        val h2 = RenderMath.hash01(variant * 68917 + 71)
        x[index] = 0.06f + h1 * 0.88f
        y[index] = 0.10f + h2 * 0.76f
        phase[index] = h1 * TWO_PI
        size[index] = 0.35f + h2 * 0.95f
        maxLife[index] = 6f + h1 * 10f
        life[index] = 0.35f + h2 * 0.65f
        vx[index] = (h1 - 0.5f) * 0.03f
        vy[index] = (h2 - 0.5f) * 0.03f
    }

    private companion object {
        const val DEFAULT_CAPACITY = 256
        const val TWO_PI = 6.2831855f
    }
}
