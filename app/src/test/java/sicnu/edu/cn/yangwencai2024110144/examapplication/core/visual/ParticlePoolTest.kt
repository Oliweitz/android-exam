package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ParticlePool 回归测试：固定池不得越界、模拟必须可复现且数值有限，
 * 减少动效时冻结位置，节拍爆发不能破坏池的不变量。
 */
class ParticlePoolTest {

    /** 数量超容量/负数都应被夹到 [0, capacity]。 */
    @Test
    fun activeCountIsClampedToCapacity() {
        val pool = ParticlePool(capacity = 16)
        pool.setActiveCount(10_000)
        assertEquals(16, pool.activeCount)
        pool.setActiveCount(-4)
        assertEquals(0, pool.activeCount)
    }

    /**
     * 相同初始状态 + 相同输入序列 → 完全相同的结果（视觉基线可复现）；
     * 同时保证坐标/速度/生命都是有限值，不会出现 NaN 污染 Canvas。
     */
    @Test
    fun updatesAreDeterministicAndStayFinite() {
        val first = ParticlePool(capacity = 32)
        val second = ParticlePool(capacity = 32)
        first.setActiveCount(24)
        second.setActiveCount(24)

        repeat(180) { frame ->
            val beat = (frame / 45).toLong()
            first.update(1f / 60f, 0.7f, 0.8f, beat, reducedMotion = false)
            second.update(1f / 60f, 0.7f, 0.8f, beat, reducedMotion = false)
        }

        assertArrayEquals(first.x, second.x, 0f)
        assertArrayEquals(first.y, second.y, 0f)
        assertArrayEquals(first.vx, second.vx, 0f)
        assertArrayEquals(first.vy, second.vy, 0f)
        for (index in 0 until first.activeCount) {
            assertTrue(first.x[index].isFinite())
            assertTrue(first.y[index].isFinite())
            assertTrue(first.x[index] in -1f..2f)
            assertTrue(first.y[index] in -1f..2f)
            assertTrue(first.life[index] >= 0f)
        }
    }

    /** 减少动效模式只更新相位/生命，不移动粒子（无障碍要求）。 */
    @Test
    fun reducedMotionFreezesParticles() {
        val pool = ParticlePool(capacity = 8)
        pool.setActiveCount(6)
        val frozenX = pool.x.copyOf()
        val frozenY = pool.y.copyOf()

        repeat(30) { pool.update(0.1f, 1f, 1f, 1L, reducedMotion = true) }

        assertArrayEquals(frozenX, pool.x, 0f)
        assertArrayEquals(frozenY, pool.y, 0f)
    }

    /** 爆发后继续模拟 2 秒：活跃数不超容量，生命始终在 0..1。 */
    @Test
    fun burstKeepsParticlesInsideThePool() {
        val pool = ParticlePool(capacity = 20)
        pool.setActiveCount(12)
        pool.burst(1f)
        repeat(120) { pool.update(1f / 60f, 1f, 1f, 99L, reducedMotion = false) }
        assertTrue(pool.activeCount <= pool.capacity)
        for (index in 0 until pool.activeCount) {
            assertTrue(pool.life[index] in 0f..1f)
        }
    }
}
