// OPENSTEREO-VENDOR: migrated JVM test from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT); package relocated; assertions unchanged.
package io.github.boulea7.openstereo.stereo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoConverterTest {
    private val ink = 0xff182836.toInt()
    private val jade = 0xff20d684.toInt()
    private val amber = 0xffffa62e.toInt()

    @Test fun nearObjectMovesInOppositeDirectionsAndFarObjectStaysPut() {
        val width = 400
        val image = IntArray(width) {
            when (it) {
                in 90..130 -> jade
                in 255..285 -> amber
                else -> ink
            }
        }
        val depth = FloatArray(width) { if (it in 90..130) 1f else 0f }
        val pair = StereoConverter.convert(image, width, 1, 1f, false, depth)
        for (x in 0 until width) {
            assertEquals(when (x) { in 94..134 -> jade; in 255..285 -> amber; else -> ink }, pair[x])
            assertEquals(when (x) { in 86..126 -> jade; in 255..285 -> amber; else -> ink }, pair[width + x])
        }
        // Both newly visible strips contain the rear surface, not the subject.
        assertEquals(ink, pair[92])
        assertEquals(ink, pair[width + 128])
    }

    @Test fun zeroStrengthPreservesAllPixelsAndEyeSwapIsSymmetric() {
        val width = 180
        val height = 3
        val image = IntArray(width * height) { i -> 0xff000000.toInt() or (i * 123457 and 0xffffff) }
        val ordinary = StereoConverter.convert(image, width, height, 0.8f, false)
        val swapped = StereoConverter.convert(image, width, height, 0.8f, true)
        val flat = StereoConverter.convert(image, width, height, 0f, false)
        for (y in 0 until height) {
            val row = y * width
            for (eye in 0..1) {
                val offset = 2 * row + eye * width
                assertArrayEquals(image.copyOfRange(row, row + width), flat.copyOfRange(offset, offset + width))
                val other = 2 * row + (1 - eye) * width
                assertArrayEquals(ordinary.copyOfRange(offset, offset + width), swapped.copyOfRange(other, other + width))
            }
        }
    }

    @Test fun estimatedDepthDependsOnTheImageAndKeepsBothEyesOnTheSameScanLine() {
        val width = 400
        val image = IntArray(width * 4) { if (it % width in 160..235) jade else ink }
        val inferred = StereoConverter.convert(image, width, 4, 1f, false)
        val far = StereoConverter.convert(image, width, 4, 1f, false, FloatArray(image.size))
        val leftSpan = inferred.sliceArray(0 until width).withIndex().filter { it.value == jade }
        val rightSpan = inferred.sliceArray(width until width * 2).withIndex().filter { it.value == jade }
        val centroid = leftSpan.map { it.index }.average() - rightSpan.map { it.index }.average()
        assertTrue("Content-derived depth did not separate the near object: $centroid", centroid in 2.0..8.0)
        assertArrayEquals(image.copyOfRange(0, width), far.copyOfRange(0, width))
        assertArrayEquals(far.copyOfRange(0, width), far.copyOfRange(width, width * 2))
        val flatRows = IntArray(width * 3) { when (it / width) { 0 -> amber; 1 -> jade; else -> ink } }
        val rows = StereoConverter.convert(flatRows, width, 3, 1f, false)
        assertTrue(rows.withIndex().all { (i, c) -> c == flatRows[(i / (width * 2)) * width] })
    }

    @Test fun subpixelWarpPreservesAlphaAndDoesNotCreateDarkFringes() {
        val width = 100
        val opaqueRed = 0xffff0000.toInt()
        val image = IntArray(width) { if (it >= 50) opaqueRed else 0 }
        val pair = StereoConverter.convert(image, width, 1, 1f, false, FloatArray(width) { 0.5f })
        assertEquals(0x80ff0000.toInt(), pair[50])
        assertEquals(0x80ff0000.toInt(), pair[width + 49])
        assertEquals(opaqueRed, pair[51])
    }

    @Test fun sanitizesNonFiniteSamplesAndKeepsSinglePixelFramesValid() {
        val image = intArrayOf(amber)
        assertArrayEquals(intArrayOf(amber, amber), StereoConverter.convert(image, 1, 1, 1f, false, floatArrayOf(Float.NaN)))
        val zero = StereoConverter.convert(image, 1, 1, 0f, false)
        assertArrayEquals(zero, StereoConverter.convert(image, 1, 1, Float.POSITIVE_INFINITY, false))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDepthMapsWithDifferentDimensions() {
        StereoConverter.convert(intArrayOf(ink, jade), 2, 1, 1f, false, floatArrayOf(0f))
    }
}
