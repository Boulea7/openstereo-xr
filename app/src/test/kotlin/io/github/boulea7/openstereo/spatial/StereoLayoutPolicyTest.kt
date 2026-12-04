package io.github.boulea7.openstereo.spatial

import io.github.boulea7.openstereo.core.StrengthPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP8 [StereoLayoutPolicy] 纯 JVM 契约测试（任务书指定断言）：
 * 偶数帧宽守卫、768×216 SBS 的 pair/display 宽高比、swap 眼序映射、
 * 384/1024 单眼宽的 2% 硬限像素、strength=0 视差为 0，以及三预设
 * 委托 [io.github.boulea7.openstereo.core.PlaybackPolicy.amplitudePx]
 * 且永不越过 2% 绝对硬限。
 */
class StereoLayoutPolicyTest {

    @Test
    fun evenPairWidthGuardAndEyeWidth() {
        assertTrue(StereoLayoutPolicy.isEvenPairWidth(768))
        assertTrue(StereoLayoutPolicy.isEvenPairWidth(2048))
        assertFalse(StereoLayoutPolicy.isEvenPairWidth(767))
        assertFalse(StereoLayoutPolicy.isEvenPairWidth(0))
        assertFalse(StereoLayoutPolicy.isEvenPairWidth(-2))

        assertEquals(384, StereoLayoutPolicy.eyeWidth(768))
        assertEquals(1024, StereoLayoutPolicy.eyeWidth(2048))
        // 奇数宽度向下取整（调用方应先守卫）。
        assertEquals(383, StereoLayoutPolicy.eyeWidth(767))
    }

    @Test
    fun pairAndDisplayAspectFor768x216() {
        // 768×216 是整幅 SBS：两个 384×216 单眼（16:9）。
        val pairAspect = StereoLayoutPolicy.pairAspect(pairWidth = 768, pairHeight = 216)
        assertEquals(32.0 / 9.0, pairAspect, 1e-9)
        assertEquals(3.555, pairAspect, 1e-3)

        val displayAspect = StereoLayoutPolicy.displayAspectForStereo(pairAspect)
        assertEquals(16.0 / 9.0, displayAspect, 1e-9)
        assertEquals(1.777, displayAspect, 1e-3)
    }

    @Test
    fun leftEyeSourceHalfMapsSwap() {
        assertEquals(StereoLayoutPolicy.EyeSourceHalf.LEFT, StereoLayoutPolicy.leftEyeSourceHalf(swap = false))
        assertEquals(StereoLayoutPolicy.EyeSourceHalf.RIGHT, StereoLayoutPolicy.leftEyeSourceHalf(swap = true))
    }

    @Test
    fun twoPercentCapPixelsForEyeWidths384And1024() {
        // 384 * 0.02 = 7.68；1024 * 0.02 = 20.48。
        assertEquals(7.68f, StereoLayoutPolicy.maxParallaxPx(384), 1e-6f)
        assertEquals(20.48f, StereoLayoutPolicy.maxParallaxPx(1024), 1e-6f)
        // 整数硬限向下取整，保证合成偏移不越限。
        assertEquals(7, StereoLayoutPolicy.capParallaxPx(384))
        assertEquals(20, StereoLayoutPolicy.capParallaxPx(1024))
    }

    @Test
    fun zeroStrengthGivesZeroParallax() {
        assertEquals(0, StereoLayoutPolicy.parallaxPx(strength = 0f, eyeWidth = 384))
        assertEquals(0, StereoLayoutPolicy.parallaxPx(strength = 0f, eyeWidth = 1024))
        // 非法宽度安全返回 0。
        assertEquals(0, StereoLayoutPolicy.parallaxPx(0.45f, eyeWidth = 0))
    }

    @Test
    fun presetParallaxDelegatesToKernelAndNeverExceedsTwoPercentCap() {
        listOf(384, 1024).forEach { eyeWidth ->
            StrengthPreset.entries.forEach { preset ->
                val px = StereoLayoutPolicy.parallaxPx(preset.strength, eyeWidth)
                val kernel = io.github.boulea7.openstereo.core.PlaybackPolicy
                    .amplitudePx(preset.strength, eyeWidth)
                assertEquals("${preset.name} @ $eyeWidth delegates to kernel", kernel, px)
                assertTrue(
                    "${preset.name} @ $eyeWidth px=$px must stay under 2% cap " +
                        "(${StereoLayoutPolicy.capParallaxPx(eyeWidth)})",
                    px <= StereoLayoutPolicy.capParallaxPx(eyeWidth),
                )
            }
        }
    }

    @Test
    fun outOfRangeStrengthIsCoercedAndCapHolds() {
        // strength=5 被内核 coerce 到 1；1% 内核值 10px（1024 眼宽）仍低于 2%  cap 20。
        assertEquals(10, StereoLayoutPolicy.parallaxPx(5f, 1024))
        assertEquals(0, StereoLayoutPolicy.parallaxPx(-1f, 1024))
    }
}
