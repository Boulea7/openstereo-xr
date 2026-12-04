// OPENSTEREO-VENDOR: migrated JVM test from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT); package relocated; assertions unchanged.
package io.github.boulea7.openstereo.media

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSizeTest {
    @Test fun measuredFastAndSlowDeviceTimingsGiveDifferentDecisions() {
        val size = PlaybackSize()
        val around38 = listOf(36L, 40L, 37L, 38L, 39L, 38L)
        val around60 = listOf(56L, 64L, 58L, 61L, 63L, 58L)
        repeat(120) { size.record(around38[it % around38.size]) }
        assertEquals(384, size.edge)
        repeat(8) { size.record(around60[it % around60.size]) }
        assertEquals(320, size.edge)
        repeat(80) { size.record(around38[it % around38.size]) }
        assertEquals(320, size.edge)
    }

    @Test fun coldFrameInvalidTimesAndIsolatedStallsDoNotResize() {
        val size = PlaybackSize()
        size.record(-3)
        size.record(0)
        size.record(3200)
        repeat(300) { size.record(if (it % 17 == 1) Long.MAX_VALUE else 38L) }
        assertEquals(384, size.edge)
    }

    @Test fun slowFramesMustPersistAnd24FpsBudgetIsNotRoundedDown() {
        val size = PlaybackSize()
        repeat(70) { size.record(41) }
        assertEquals(384, size.edge)
        size.reset()
        size.record(10)
        repeat(7) { size.record(42) }
        assertEquals(384, size.edge)
        size.record(42)
        assertEquals(320, size.edge)
    }

    @Test fun promotionNeeds32DistinctWarmFramesAndAdvancesOneStepAtATime() {
        val size = PlaybackSize()
        size.record(120)
        repeat(31) { size.record(15) }
        assertEquals(384, size.edge)
        size.record(15)
        assertEquals(448, size.edge)
        size.record(250)
        repeat(32) { size.record(15) }
        assertEquals(512, size.edge)
        repeat(100) { size.record(15) }
        assertEquals(640, size.edge)
    }

    @Test fun reactsToSustainedDutyCycleAndAllowsFourSlowFramesAfterAStableRun() {
        val size = PlaybackSize()
        repeat(40) { size.record(38) }
        repeat(4) { size.record(60) }
        assertEquals(384, size.edge)
        size.record(60)
        assertEquals(320, size.edge)
        size.reset()
        repeat(20) { i ->
            size.record(if (size.edge == 384 && i % 2 == 0) 66 else 30)
        }
        assertEquals(320, size.edge)
    }

    @Test fun failedResolutionProbeSettlesUntilAdditionalHeadroomArrives() {
        val size = PlaybackSize()
        val levels = mutableSetOf<Int>()
        repeat(280) { i ->
            size.record(if (size.edge == 384) 24 else 54)
            if (i > 80) levels += size.edge
        }
        assertEquals(setOf(384), levels)
        repeat(100) { size.record(if (size.edge == 384) 16 else 35) }
        assertEquals(448, size.edge)
    }

    @Test fun slowestDeviceIsBoundedAndNewSourceStartsWithoutPreviousEvidence() {
        val size = PlaybackSize()
        repeat(120) { size.record(62) }
        assertEquals(256, size.edge)
        size.reset()
        assertEquals(384, size.edge)
        repeat(34) { size.record(24) }
        assertEquals(448, size.edge)
        repeat(50) { size.record(if (size.edge == 448) 54 else 24) }
        assertEquals(384, size.edge)
        size.reset()
        repeat(33) { size.record(24) }
        assertEquals(448, size.edge)
    }
}
