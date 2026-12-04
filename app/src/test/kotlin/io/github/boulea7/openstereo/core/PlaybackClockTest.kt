package io.github.boulea7.openstereo.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [PlaybackClock] 与 [formatClock] 的确定性 JVM 测试（WP3）。
 * 时钟全部由手动读数驱动，不依赖 SystemClock / Android。
 */
class PlaybackClockTest {

    private class ManualClock(var elapsed: Long = 0L) : () -> Long {
        override fun invoke(): Long = elapsed
        fun advance(ms: Long) {
            elapsed += ms
        }
    }

    @Test
    fun formatClockRendersMinutesAndSecondsUnderOneHour() {
        assertEquals("0:00", formatClock(0L))
        assertEquals("0:05", formatClock(5_000L))
        assertEquals("1:05", formatClock(65_000L))
        assertEquals("0:59", formatClock(59_999L))
        // 负数按 0 处理。
        assertEquals("0:00", formatClock(-1_000L))
    }

    @Test
    fun formatClockRendersHoursWithPaddedMinutesAndSeconds() {
        assertEquals("1:00:00", formatClock(3_600_000L))
        assertEquals("1:01:01", formatClock(3_661_000L))
        assertEquals("12:34:56", formatClock(45_296_000L))
    }

    @Test
    fun anchorClockAdvancesWithInjectedElapsed() {
        val clock = ManualClock(0L)
        val playback = PlaybackClock(clock).apply { durationMs = 60_000L }
        playback.reset(positionMs = 1_000L, elapsed = 0L)

        clock.advance(500L)
        assertEquals(1_500L, playback.positionMs(audioPositionMs = null, audioActive = false))

        clock.advance(2_000L)
        assertEquals(3_500L, playback.positionMs(null, audioActive = false))
    }

    @Test
    fun positionIsClampedToDurationAndZero() {
        val clock = ManualClock(0L)
        val playback = PlaybackClock(clock).apply { durationMs = 10_000L }
        playback.reset(positionMs = 9_000L, elapsed = 0L)

        clock.advance(2_000L)
        // 9000 + 2000 = 11000 → clamp 到 duration。
        assertEquals(10_000L, playback.positionMs(null, audioActive = false))

        // 时钟读数回退（手动时钟）导致锚点推算为负 → clamp 到 0。
        clock.elapsed = 100L
        playback.reset(positionMs = 0L, elapsed = 1_000L)
        assertEquals(0L, playback.positionMs(null, audioActive = false))

        // 音频位置越界同样 clamp。
        assertEquals(10_000L, playback.positionMs(99_999L, audioActive = true))
        assertEquals(0L, playback.positionMs(-50L, audioActive = true))
    }

    @Test
    fun audioActivePrefersAudioPositionOverAnchorClock() {
        val clock = ManualClock(0L)
        val playback = PlaybackClock(clock).apply { durationMs = 60_000L }
        playback.reset(positionMs = 0L, elapsed = 0L)
        clock.advance(100_000L) // 纯锚点时钟会跑到 100s，远超 duration

        // 音频活跃时采用音频位置（即使传入非空）。
        assertEquals(4_200L, playback.positionMs(4_200L, audioActive = true))

        // 音频不活跃时忽略音频位置，走锚点推算并 clamp。
        assertEquals(60_000L, playback.positionMs(4_200L, audioActive = false))

        // 音频活跃但位置为 null（端口未报告）→ 回退锚点时钟。
        assertEquals(60_000L, playback.positionMs(audioPositionMs = null, audioActive = true))
    }

    @Test
    fun freezeAtPinsAnchorToCurrentClock() {
        val clock = ManualClock(1_000L)
        val playback = PlaybackClock(clock).apply { durationMs = 60_000L }

        playback.freezeAt(3_000L) // 锚点 3000ms，锚点 elapsed=1000
        clock.advance(1_500L)     // now elapsed = 2500
        assertEquals(4_500L, playback.positionMs(null, audioActive = false))

        // freezeAt 负数位置按 0。
        playback.freezeAt(-10L)
        assertEquals(0L, playback.positionMs(null, audioActive = false))
    }
}
