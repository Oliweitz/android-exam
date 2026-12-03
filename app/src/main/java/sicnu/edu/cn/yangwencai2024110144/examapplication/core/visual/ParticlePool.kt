package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import kotlin.math.cos
import kotlin.math.sin

/**
 * 固定的粒子池（纯 Kotlin，可单测）：数组在构造时一次性分配，
 * 粒子生命周期内只复写数值，不在帧循环里创建对象。
 *
 * 坐标使用 0..1 归一化空间，渲染器再映射到画布尺寸，因此截图/海报
 * 用不同分辨率渲染时不会改变构图比例。
 *
 * 数据布局是 SoA（Structure of Arrays）：每个属性一个 FloatArray，
 * 而不是 `Array<Particle>`。这样遍历时内存连续、不会产生单粒子对象，
 * 也方便只读取部分字段（例如渲染只关心 position/size/life）。
 */
class ParticlePool(val capacity: Int = DEFAULT_CAPACITY) {

    /** 粒子位置，归一化 0..1；允许超出一点用于环绕出场。 */
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)

    /** 速度，单位是“每秒归一化距离”。 */
    val vx = FloatArray(capacity)
    val vy = FloatArray(capacity)

    /** 剩余生命比例 0..1；渲染透明度与它成正比。 */
    val life = FloatArray(capacity)

    /** 本粒子这一轮的总寿命（秒），用于把 life 从 1 减到 0。 */
    val maxLife = FloatArray(capacity)

    /** 尺寸系数（约 0.35..1.3），渲染时乘到基准半径上。 */
    val size = FloatArray(capacity)

    /** 每个粒子的固定相位，给力场公式增加个体差异，避免所有粒子同步摆动。 */
    private val phase = FloatArray(capacity)

    /** 环形游标：重生/爆发轮流从不同下标开始，保证分布均匀。 */
    private var respawnCursor = 0
    private var burstCursor = 0

    private var lastBeatSequence = 0L
    private var timeSec = 0f

    /** 当前参与模拟与绘制的粒子数；画质/密度变化时只改这个值，不重建数组。 */
    var activeCount: Int = 0
        private set

    init {
        require(capacity > 0) { "ParticlePool capacity must be positive" }
    }

    /**
     * 调整活跃粒子数量（例如画质降档或 density 滑杆变化）。
     *
     * 增加时优先复用当前已死（life <= 0）的槽位；减少时只收缩 activeCount，
     * 数组本身保留，之后再次增加可以立刻恢复，不会产生分配峰值。
     */
    fun setActiveCount(count: Int) {
        val target = count.coerceIn(0, capacity)
        if (target > activeCount) {
            for (i in activeCount until target) {
                if (life[i] <= 0f) spawn(i, i * 31 + 7)
            }
        }
        activeCount = target
    }

    /**
     * 推进一帧粒子模拟。
     *
     * 流程：
     * 1. 更新时间（速度受 motion 控制）；检测 beatSequence 变化并触发一次爆发；
     * 2. 为每个粒子计算一个缓慢变化的旋涡力场（两组正弦叠加）；
     * 3. 速度累加力场并乘阻尼，位置按速度积分；
     * 4. 越界后从对侧环绕入场，形成“星云无限流动”的观感；
     * 5. 生命递减，耗尽后立即在随机位置重生。
     *
     * [reducedMotion] 时只更新相位、不移动粒子，满足“减少动效”无障碍要求。
     */
    fun update(
        dtSec: Float,
        motion: Float,
        level: Float,
        beatSequence: Long,
        reducedMotion: Boolean
    ) {
        // 夹取 dt，防止应用切后台/卡顿后一帧跳很远导致粒子“瞬移”。
        val dt = dtSec.coerceIn(0f, 0.08f)
        timeSec += dt * (0.4f + motion.coerceIn(0f, 1f))

        val beat = beatSequence != lastBeatSequence
        lastBeatSequence = beatSequence
        if (beat && !reducedMotion && activeCount > 0) {
            burst(level)
        }
        if (reducedMotion || dt <= 0f) return

        val m = motion.coerceIn(0f, 1f)
        // motion 越大阻尼越接近 1，粒子滑行更远；越小则更快停下。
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

            // 从画布外 0.08 的缓冲区回绕到另一端，避免在边缘看到“凭空出现”。
            if (x[i] < -0.08f) x[i] = 1.08f
            if (x[i] > 1.08f) x[i] = -0.08f
            if (y[i] < -0.08f) y[i] = 1.08f
            if (y[i] > 1.08f) y[i] = -0.08f

            // life 归一化到 0..1；寿命耗尽后换一个确定性变体重生，保持分布稳定。
            life[i] -= dt / maxLife[i].coerceAtLeast(0.1f)
            if (life[i] <= 0f) {
                respawnCursor = (respawnCursor + 1) % capacity
                spawn(i, i * 53 + respawnCursor * 17 + 11)
            }
        }
    }

    /**
     * 节拍爆发：把一批粒子从画面中心向外抛出。
     *
     * 数量随 [strength]（通常是音频 level）增大；每个粒子的角度、速度、
     * 寿命都用 hash01 + 下标决定，因此同一帧的爆发是确定性的、可截图复现。
     */
    fun burst(strength: Float) {
        if (activeCount <= 0) return
        val s = strength.coerceIn(0f, 1f)
        val count = (12 + s * 36f).toInt().coerceIn(8, activeCount)
        for (j in 0 until count) {
            val i = (burstCursor + j) % activeCount
            val angle = RenderMath.hash01(i * 7349 + j * 131 + 3) * TWO_PI
            val speed = 0.10f + 0.22f * s *
                (0.4f + RenderMath.hash01(i * 33 + j * 7 + 1) * 0.6f)
            // 起点在中心附近抖动，避免所有粒子从同一个点射出。
            x[i] = 0.5f + (RenderMath.hash01(i * 11 + j * 7 + 5) - 0.5f) * 0.10f
            y[i] = 0.46f + (RenderMath.hash01(i * 17 + j * 3 + 9) - 0.5f) * 0.10f
            vx[i] = cos(angle) * speed
            vy[i] = sin(angle) * speed * 1.15f
            maxLife[i] = 2.4f + RenderMath.hash01(i + j * 91 + 13) * 2.2f
            life[i] = 1f
        }
        burstCursor = (burstCursor + count) % activeCount
    }

    /** 清空所有状态；切换画风/截图重置时调用，保证下一次从干净状态开始。 */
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

    /**
     * 在指定槽位生成一个新粒子。
     * [variant] 是确定性的“随机种子”，同一槽位+变体永远得到同一组初始属性。
     */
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
