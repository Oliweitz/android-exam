package sicnu.edu.cn.yangwencai2024110144.examapplication.core.visual

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParticlePoolTest {

    @Test
    fun activeCountIsClampedToCapacity() {
        val pool = ParticlePool(capacity = 16)
        pool.setActiveCount(10_000)
        assertEquals(16, pool.activeCount)
        pool.setActiveCount(-4)
        assertEquals(0, pool.activeCount)
    }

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
