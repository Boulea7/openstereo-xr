// OPENSTEREO-VENDOR: migrated JVM test from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT); package relocated; assertions unchanged.
package io.github.boulea7.openstereo.depth

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class MonocularDepthTest {
    @Test fun preservesNearFarOrderAndSamplesPixelCenters() {
        val output = resampleInverseDepth(floatArrayOf(10f, 30f, 10f, 30f), 2, 2, 4, 1)
        assertArrayEquals(floatArrayOf(0f, 0.25f, 0.75f, 1f), output, 1e-6f)
    }

    @Test fun mapsConstantDepthToOnePlaneAcrossTheImage() {
        val output = resampleInverseDepth(floatArrayOf(-4f), 1, 1, 2, 3)
        assertArrayEquals(FloatArray(6) { 0.5f }, output, 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonFiniteModelOutputBeforeWarping() {
        resampleInverseDepth(floatArrayOf(0f, Float.NaN), 2, 1, 2, 1)
    }
}
