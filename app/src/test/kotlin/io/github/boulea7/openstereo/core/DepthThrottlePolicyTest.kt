package io.github.boulea7.openstereo.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [DepthThrottlePolicy] 与 [LatestDepthCache] 的确定性 JVM 测试（WP3）。
 */
class DepthThrottlePolicyTest {

    private class ManualClock(var now: Long = 0L) : () -> Long {
        override fun invoke(): Long = now
    }

    @Test
    fun firstRequestIsAlwaysAllowedAndMarksState() {
        val clock = ManualClock(0L)
        val policy = DepthThrottlePolicy(clock)

        assertTrue(policy.shouldRequest(sizeKey = "384x216", generation = 0L))
        policy.markRequested("384x216", generation = 0L)

        // 标记后同一尺寸/代际在间隔内被节流。
        clock.now = 50L
        assertFalse(policy.shouldRequest("384x216", 0L))
    }

    @Test
    fun sameKeyAndGenerationEnforces120MsInterval() {
        val clock = ManualClock(0L)
        val policy = DepthThrottlePolicy(clock)
        policy.markRequested("640x360", generation = 3L, now = 0L)

        clock.now = 119L
        assertFalse("119ms must still be throttled", policy.shouldRequest("640x360", 3L))

        clock.now = 120L
        assertTrue("120ms boundary must allow", policy.shouldRequest("640x360", 3L))

        policy.markRequested("640x360", 3L, now = 120L)
        clock.now = 239L
        assertFalse(policy.shouldRequest("640x360", 3L))
        clock.now = 240L
        assertTrue(policy.shouldRequest("640x360", 3L))

        assertEquals(120L, policy.minIntervalMs)
    }

    @Test
    fun sizeKeyChangeBypassesThrottleImmediately() {
        val clock = ManualClock(0L)
        val policy = DepthThrottlePolicy(clock)
        policy.markRequested("384x216", generation = 0L, now = 0L)

        clock.now = 10L
        // 自适应档位切换尺寸：即使只过 10ms 也立即请求。
        assertTrue(policy.shouldRequest("640x360", generation = 0L))
        // 旧尺寸仍按旧标记节流。
        assertFalse(policy.shouldRequest("384x216", generation = 0L))
    }

    @Test
    fun generationChangeBypassesThrottleImmediately() {
        val clock = ManualClock(0L)
        val policy = DepthThrottlePolicy(clock)
        policy.markRequested("384x216", generation = 0L, now = 0L)

        clock.now = 5L
        // seek / 换源 / 模式切换使代际 +1：立即请求。
        assertTrue(policy.shouldRequest("384x216", generation = 1L))
        // 同代际仍节流。
        assertFalse(policy.shouldRequest("384x216", generation = 0L))
    }

    @Test
    fun resetClearsMemoryAndLatestDepthCacheKeepsSingleSlot() {
        val clock = ManualClock(100L)
        val policy = DepthThrottlePolicy(clock)
        policy.markRequested("384x216", generation = 2L, now = 100L)
        clock.now = 105L
        assertFalse(policy.shouldRequest("384x216", 2L))

        policy.reset()
        assertTrue("reset makes the next request first-like", policy.shouldRequest("384x216", 2L))

        // LatestDepthCache 单槽：后写覆盖先写，clear 后为空。
        val cache = LatestDepthCache<IntArray>()
        assertNull(cache.get())
        val first = intArrayOf(1, 2, 3)
        val second = intArrayOf(9, 8, 7)
        cache.put(first)
        assertTrue(cache.get() === first)
        cache.put(second)
        assertTrue("single slot must keep only the latest", cache.get() === second)
        cache.clear()
        assertNull(cache.get())
    }
}
