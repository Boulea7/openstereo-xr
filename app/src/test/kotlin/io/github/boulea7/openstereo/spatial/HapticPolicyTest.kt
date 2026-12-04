package io.github.boulea7.openstereo.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP8 [HapticPolicy] 纯 JVM 测试（任务书 HapticPolicyTest）：
 * 九个 [HapticAction] 全部映射到合法脉冲；三个语义通道的基准三元组与
 * wordspace 真机口径一致（45/180/18、32/220/14、68/120/28）；
 * [HapticPolicy.isValid] 的 level 0..100 / freq 50..500 / dur 5..200
 * 边界锁定。
 */
class HapticPolicyTest {

    @Test
    fun everyActionMapsToValidPattern() {
        assertEquals(9, HapticAction.entries.size)
        HapticAction.entries.forEach { action ->
            val pattern = HapticPolicy.patternFor(action)
            assertTrue("$action pattern must be valid: $pattern", HapticPolicy.isValid(pattern))
        }
    }

    @Test
    fun canonicalChannelTriplesMatchDeliberatePulseSpec() {
        // commitPinch（OPEN_FILE / SEEK_COMMIT）= 45 / 180 / 18。
        assertEquals(HapticPattern(45, 180, 18), HapticPolicy.patternFor(HapticAction.OPEN_FILE))
        assertEquals(HapticPattern(45, 180, 18), HapticPolicy.patternFor(HapticAction.SEEK_COMMIT))

        // confirmSelection（播放 / 模式 / 预设 / 交换 / 对比）= 32 / 220 / 14。
        listOf(
            HapticAction.TOGGLE_PLAY,
            HapticAction.MODE_SWITCH,
            HapticAction.PRESET,
            HapticAction.SWAP,
            HapticAction.COMPARE,
        ).forEach { action ->
            assertEquals("$action", HapticPattern(32, 220, 14), HapticPolicy.patternFor(action))
        }

        // destructiveConfirm（DESTRUCTIVE）= 68 / 120 / 28。
        assertEquals(HapticPattern(68, 120, 28), HapticPolicy.patternFor(HapticAction.DESTRUCTIVE))
    }

    @Test
    fun mapErrorHasDistinctStrongerPattern() {
        val error = HapticPolicy.patternFor(HapticAction.MAP_ERROR)
        assertEquals(HapticPattern(72, 96, 42), error)
        assertTrue(HapticPolicy.isValid(error))
        // 错误提示与普通确认在频率 / 时长上可区分。
        val confirm = HapticPolicy.patternFor(HapticAction.PRESET)
        assertTrue(error.frequencyHz < confirm.frequencyHz)
        assertTrue(error.durationMs > confirm.durationMs)
    }

    @Test
    fun isValidAcceptsRangeBoundaries() {
        assertTrue(HapticPolicy.isValid(HapticPattern(0, 50, 5)))
        assertTrue(HapticPolicy.isValid(HapticPattern(100, 500, 200)))
        assertTrue(HapticPolicy.isValid(HapticPattern(45, 180, 18)))
    }

    @Test
    fun isValidRejectsOutOfRangeFields() {
        assertFalse(HapticPolicy.isValid(HapticPattern(-1, 180, 18)))
        assertFalse(HapticPolicy.isValid(HapticPattern(101, 180, 18)))
        assertFalse(HapticPolicy.isValid(HapticPattern(45, 49, 18)))
        assertFalse(HapticPolicy.isValid(HapticPattern(45, 501, 18)))
        assertFalse(HapticPolicy.isValid(HapticPattern(45, 180, 4)))
        assertFalse(HapticPolicy.isValid(HapticPattern(45, 180, 201)))
    }

    @Test
    fun noopPortSwallowsAllCues() {
        val port: OpenHapticPort = NoopOpenHaptics
        port.commitPinch()
        port.confirmSelection()
        port.destructiveConfirm()
        HapticAction.entries.forEach { port.cue(it) }
        // 能走到这里即说明 Noop 不抛异常。
        assertTrue(true)
    }
}
