package io.github.boulea7.openstereo

import android.app.Instrumentation
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.SampleKind
import io.github.boulea7.openstereo.app.ports.FramePixels
import io.github.boulea7.openstereo.app.ports.android.OpenStereoControllers
import io.github.boulea7.openstereo.depth.AndroidMonocularModelSession
import io.github.boulea7.openstereo.depth.MonocularDepth
import io.github.boulea7.openstereo.depth.NeuralModel
import io.github.boulea7.openstereo.stereo.StereoConverter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZipDepthPlaybackTest {
    private fun withPlayer(block: suspend (Instrumentation, OpenStereoController) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        val preferences = "instrumentation_stereo_" + UUID.randomUUID()
        val isolated = object : ContextWrapper(target) {
            override fun getApplicationContext() = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                target.getSharedPreferences(preferences, mode)
        }
        val controller = OpenStereoControllers.create(isolated)
        try {
            runBlocking { withTimeout(30_000) { block(instrumentation, controller) } }
        } finally {
            instrumentation.runOnMainSync { controller.release() }
            target.deleteSharedPreferences(preferences)
        }
    }

    @Test fun productionPlayerKeepsThePhotoFlatUntilEnabledAndRestoresItOnDisable() = withPlayer { ui, player ->
        ui.runOnMainSync { player.openSample(SampleKind.PHOTO) }
        val flat = player.state.first { it.frameEpoch > 0 }
        val original = player.frames.value!!
        assertFalse(flat.converting)
        assertNull(flat.modelBackend)
        for (y in 0 until original.height) {
            val row = y * original.width * 2
            assertTrue((0 until original.width).all { x ->
                original.pixels[row + x] == original.pixels[row + original.width + x]
            })
        }
        ui.runOnMainSync { player.setConversionEnabled(true) }
        val converted = player.state.first {
            it.frameEpoch > flat.frameEpoch && it.modelBackend?.startsWith("ZipDepth Base") == true
        }
        assertTrue(converted.converting)
        assertFalse(original.pixels.contentEquals(player.frames.value!!.pixels))
        ui.runOnMainSync { player.setConversionEnabled(false) }
        player.state.first { !it.converting && it.frameEpoch > converted.frameEpoch }
        assertArrayEquals(original.pixels, player.frames.value!!.pixels)
    }

    @Test fun productionVideoPublishesZipDepthWhilePlayingAndAtAPausedSeek() = withPlayer { ui, player ->
        ui.runOnMainSync { player.openSample(SampleKind.MOTION) }
        val flat = player.state.first { it.frameEpoch > 0 && it.playing }
        assertFalse(flat.converting)
        ui.runOnMainSync { player.setConversionEnabled(true) }
        val inferred = player.state.first {
            it.playing && it.frameEpoch > flat.frameEpoch && it.modelBackend?.startsWith("ZipDepth Base") == true
        }
        assertNotNull(inferred.inferenceP95Ms)
        val moving = player.state.first { it.frameEpoch > inferred.frameEpoch && it.positionMs > inferred.positionMs }
        ui.runOnMainSync { player.togglePlay() }
        val paused = player.state.first { !it.playing && it.frameEpoch > moving.frameEpoch }
        ui.runOnMainSync { player.seek(900) }
        player.state.first {
            !it.playing && it.positionMs == 900L && it.frameEpoch > paused.frameEpoch &&
                it.modelBackend?.startsWith("ZipDepth Base") == true && it.inferenceP95Ms != null
        }
    }

    @Test fun pinnedZipDepthLoadsAndExecutesItsGraph() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = BitmapFactory.decodeResource(context.resources, R.raw.sample_photo)
        try {
            MonocularDepth(context, NeuralModel.ZIPDEPTH).use { model ->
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
