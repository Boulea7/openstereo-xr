package io.github.boulea7.openstereo

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.boulea7.openstereo.app.ports.FramePixels
import io.github.boulea7.openstereo.depth.AndroidMonocularModelSession
import io.github.boulea7.openstereo.stereo.StereoConverter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZipDepthPlaybackTest {
    @Test fun pinnedZipDepthLoadsAndExecutesItsGraph() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = BitmapFactory.decodeResource(context.resources, R.raw.sample_photo)
        try {
            io.github.boulea7.openstereo.depth.MonocularDepth(context,
                io.github.boulea7.openstereo.depth.NeuralModel.ZIPDEPTH).use { model ->
                val depth = model.estimate(bitmap)
                assertEquals(bitmap.width * bitmap.height, depth.size)
                assertTrue(depth.all { it.isFinite() })
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun bundledModelProducesDistinctEyesFromLocalPhoto() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val image = context.resources.openRawResource(R.raw.sample_photo).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })!!
        }
        val width = image.width
        val height = image.height
        val pixels = IntArray(width * height)
        try {
            image.getPixels(pixels, 0, width, 0, 0, width, height)
        } finally {
            image.recycle()
        }
        AndroidMonocularModelSession(context).use { session ->
            val result = session.estimate(FramePixels(width, height, pixels))
            assertTrue("Expected bundled ZipDepth; actual ${result.backend}", result.backend.startsWith("ZipDepth Base"))
            assertEquals(pixels.size, result.depth01.size)
            assertTrue(result.depth01.all { it.isFinite() && it in 0f..1f })
            assertTrue(result.depth01.max() - result.depth01.min() > .25f)
            val stereo = StereoConverter.convert(pixels, width, height, result.standardSeparation / .02f,
                false, result.depth01, .5f)
            assertTrue((0 until height).any { y ->
                val row = y * width * 2
                (0 until width).any { x -> stereo[row + x] != stereo[row + width + x] }
            })
            instrumentation.sendStatus(2, Bundle().apply {
                putString("depth_model", result.backend)
                putLong("first_request_ms", result.elapsedMs)
            })
        }
    }
}
