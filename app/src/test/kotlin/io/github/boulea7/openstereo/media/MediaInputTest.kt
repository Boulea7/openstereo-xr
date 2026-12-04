// OPENSTEREO-VENDOR: migrated JVM test from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT); package relocated; assertions unchanged.
package io.github.boulea7.openstereo.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MediaInputTest {
    @Test fun imageScalingKeepsPortraitAndLandscapeInsideTheRequestedBox() {
        assertEquals(FrameSize(640, 360), FrameSize(3840, 2160).fitted(640))
        assertEquals(FrameSize(360, 640), FrameSize(3840, 2160).rotated(90).fitted(640))
        assertEquals(FrameSize(360, 640), FrameSize(3840, 2160).rotated(270).fitted(640))
        assertEquals(FrameSize(640, 360), FrameSize(3840, 2160).rotated(180).fitted(640))
        assertEquals(FrameSize(64, 32), FrameSize(64, 32).fitted(640))
    }

    @Test fun frameBoundsStayPositiveAndLimitAllocationForLargeInputs() {
        assertEquals(FrameSize(1920, 1), FrameSize(Int.MAX_VALUE, 1).fitted(Int.MAX_VALUE))
        assertEquals(FrameSize(1, 1920), FrameSize(1, Int.MAX_VALUE).fitted(3072))
        assertThrows(IllegalArgumentException::class.java) { FrameSize(2, 0) }
        assertThrows(IllegalArgumentException::class.java) { FrameSize(10, 10).fitted(0) }
    }

    @Test fun seekingBeforeStartOrAtEofAlwaysRequestsAFrameInsideTheVideo() {
        assertEquals(0L, frameTimeUs(-1, 3000))
        assertEquals(102_000L, frameTimeUs(102, 3000))
        assertEquals(2_999_000L, frameTimeUs(3000, 3000))
        assertEquals(0L, frameTimeUs(Long.MAX_VALUE, 1))
        assertEquals(Long.MAX_VALUE / 1000L * 1000L, frameTimeUs(Long.MAX_VALUE, Long.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java) { frameTimeUs(0, 0) }
    }
}
