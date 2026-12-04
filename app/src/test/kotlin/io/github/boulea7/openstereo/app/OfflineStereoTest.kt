package io.github.boulea7.openstereo.app

import io.github.boulea7.openstereo.app.ports.FramePixels
import io.github.boulea7.openstereo.app.support.ControllerFixtures
import io.github.boulea7.openstereo.core.InferenceWindow
import io.github.boulea7.openstereo.data.InMemorySettingsKeyValueStore
import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.data.OpenSettingsStore
import io.github.boulea7.openstereo.depth.TemporalDepth
import io.github.boulea7.openstereo.stereo.SourceLayout
import io.github.boulea7.openstereo.stereo.StereoConverter
import io.github.boulea7.openstereo.stereo.separationFraction
import org.junit.Assert.*
import org.junit.Test

class OfflineStereoTest {
    @Test fun consentAndZeroStrengthSkipInferenceAndPreserveBothEyes() {
        val f = ControllerFixtures()
        f.media.isVideo = false
        val c = f.controller()
        c.openSample(SampleKind.PHOTO)
        f.drain()
        val original = c.frames.value!!.pixels.copyOf()
        assertFalse(c.state.value.converting)
        assertEquals(0, f.depthFactory.created)
        c.setStrength(0f)
        c.setConversionEnabled(true)
        f.drain()
        assertEquals(0, f.depthFactory.created)
        assertArrayEquals(original, c.frames.value!!.pixels)
        c.setStrength(.45f)
        f.drain()
        assertEquals(1, f.depth.calls.size)
        c.setConvergence(.7f)
        c.commitConvergence()
        f.drain()
        assertEquals(1, f.depth.calls.size)
        assertEquals(.7f, f.checkpoints.last()!!.convergence, .0001f)
        c.setConversionEnabled(false)
        f.drain()
        assertArrayEquals(original, c.frames.value!!.pixels)
    }

    @Test fun videoPublishesDuringInferenceAndDiscardsACompletedRequestFromBeforeACut() {
        val f = ControllerFixtures()
        val work = java.util.concurrent.LinkedBlockingQueue<Runnable>()
        val executor = object : java.util.concurrent.AbstractExecutorService() {
            override fun execute(command: Runnable) { work.add(command) }
            override fun isShutdown() = false
            override fun isTerminated() = false
            override fun shutdown() = Unit
            override fun shutdownNow() = mutableListOf<Runnable>()
            override fun awaitTermination(timeout: Long, unit: java.util.concurrent.TimeUnit) = false
        }
        f.media.hasAudioTrack = false
        f.media.framePixels = IntArray(32 * 24) { 0xff101010.toInt() }
        val c = f.controller(executor)
        c.openSample(SampleKind.MOTION)
        f.drain()
        c.setConversionEnabled(true)
        f.drain()
        assertEquals(1, work.size)
        val firstEpoch = c.state.value.frameEpoch
        f.advance(200)
        assertTrue(c.state.value.frameEpoch > firstEpoch)
        assertEquals(1, work.size)
        f.media.framePixels = IntArray(32 * 24) { 0xffeeeeee.toInt() }
        f.advance(100)
        work.remove().run()
        f.advance(100)
        assertNull(c.state.value.modelBackend)
        assertNull(c.state.value.inferenceP95Ms)
        assertEquals(1, work.size)
        work.remove().run()
        f.advance(50)
        assertEquals(f.depth.backend, c.state.value.modelBackend)
        c.setDepthMode(DepthMode.QUICK)
        c.setConversionEnabled(false)
        f.drain()
        c.setConversionEnabled(true)
        f.drain()
        assertEquals(DepthMode.QUICK, c.state.value.depthMode)
        c.release()
        while (work.isNotEmpty()) work.remove().run()
        assertTrue(f.depth.closed)
    }

    @Test fun oneTimeSharesCanRenderWithoutOverwritingDurableStereoPreferences() {
        val f = ControllerFixtures()
        f.media.isVideo = false
        val stored = "content://media/stored"
        val temporary = "content://media/temporary"
        f.checkpoints.accessible = { it == stored }
        val c = f.controller()
        c.openMediaUri(stored)
        f.drain()
        c.openMediaUri(temporary)
        f.drain()
        c.setConversionEnabled(true)
        f.drain()
        c.checkpoint(force = true)
        assertEquals(temporary, c.state.value.uri)
        assertTrue(c.state.value.converting)
        assertEquals(stored, f.checkpoints.last()!!.uri)
        assertTrue(f.checkpoints.entries.none { it.uri == temporary })
    }

    @Test fun packedSourcesCannotEnterNeuralOrMapModeViaAnOldPreference() {
        val f = ControllerFixtures()
        f.media.isVideo = false
        f.media.title = "stereo.HSBS.jpg"
        f.media.frameWidth = 4
        f.media.frameHeight = 1
        f.media.framePixels = intArrayOf(1, 2, 10, 20)
        val uri = "content://media/packed"
        f.checkpoints.save(OpenResumeEntry(uri = uri, conversionEnabled = true, depthMode = "MODEL",
            layoutOverride = SourceLayout.MONO))
        val c = f.controller()
        c.openMediaUri(uri)
        f.drain()
        c.setLayoutOverride(SourceLayout.MONO)
        c.setDepthMode(DepthMode.MODEL)
        c.openDepthMap("content://media/unrelated")
        f.drain()
        assertEquals(SourceLayout.HALF_SBS, c.state.value.sourceLayout)
        assertFalse(c.state.value.converting)
        assertEquals(0, f.depthFactory.created)
        assertArrayEquals(f.media.framePixels, c.frames.value!!.pixels)
        c.toggleSwap()
        f.drain()
        assertArrayEquals(intArrayOf(10, 20, 1, 2), c.frames.value!!.pixels)
    }

    @Test fun packedEyesKeepSamplesAndCorrectHalfResolutionAspect() {
        fun frame(w: Int, h: Int) = FramePixels(w, h, IntArray(w * h) { it + 1 })
        assertArrayEquals(intArrayOf(1, 2, 4, 5), SourceLayout.SBS.unpack(frame(5, 1), false).pixels)
        val vertical = SourceLayout.HALF_TOP_BOTTOM.unpack(frame(2, 3), true)
        assertEquals(4, vertical.width)
        assertEquals(1, vertical.height)
        assertArrayEquals(intArrayOf(5, 6, 1, 2), vertical.pixels)
        assertEquals(0.5f, SourceLayout.HALF_TOP_BOTTOM.eyeAspectScale, 0f)
        assertEquals(2f, SourceLayout.HALF_SBS.eyeAspectScale, 0f)
        assertEquals(SourceLayout.HALF_SBS, SourceLayout.detect("film-half-sbs.mp4", SourceLayout.SBS))
        assertEquals(SourceLayout.TOP_BOTTOM, SourceLayout.detect("film-sbs.mp4", SourceLayout.TOP_BOTTOM))
        assertEquals(SourceLayout.SPATIAL, SourceLayout.fromName("clip.MV-HEVC.mov"))
        assertEquals(SourceLayout.MONO, SourceLayout.fromName("surroundings.mov"))
    }

    @Test fun zeroPlaneIsIndependentOfTotalDisparity() {
        val w = 400
        val src = IntArray(w) { 0xff000000.toInt() or ((it % 250) shl 8) }
        val z = FloatArray(w) { .5f }
        val atPlane = StereoConverter.convert(src, w, 1, 1f, false, z, .5f)
        assertArrayEquals(src + src, atPlane)
        val near = StereoConverter.convert(src, w, 1, 1f, false, z, 0f)
        val far = StereoConverter.convert(src, w, 1, 1f, false, z, 1f)
        assertNotEquals(near[100], near[w + 100])
        assertEquals(near[100], far[w + 100])
        assertEquals(near[w + 100], far[100])
        assertEquals(.0055f, separationFraction(.45f), .00001f)
        assertEquals(.005f, separationFraction(.45f, .005f), .00001f)
        assertEquals(.02f, separationFraction(5f), .00001f)
        assertEquals(0f, separationFraction(Float.NaN), 0f)
    }

    @Test fun smoothingReducesSmallFlickerAndDropsHistoryAtCutsAndSeeks() {
        val filter = TemporalDepth()
        fun frame(rgb: Int) = FramePixels(8, 8, IntArray(64) { rgb })
        assertTrue(filter.beginsScene(frame(0x101010)))
        filter.smooth(floatArrayOf(.5f, .5f))
        assertFalse(filter.beginsScene(frame(0x151515)))
        assertArrayEquals(floatArrayOf(.54f, .9f), filter.smooth(floatArrayOf(.6f, .9f)), .0001f)
        assertTrue(filter.beginsScene(frame(0xffffff)))
        assertEquals(.6f, filter.smooth(floatArrayOf(.6f)).first(), 0f)
        filter.reset()
        assertTrue(filter.beginsScene(frame(0xffffff)))
    }

    @Test fun perFileProfilesSurviveAnotherSourceAndLegacyFilesStartFlat() {
        val kv = InMemorySettingsKeyValueStore()
        kv.putString("entry_uri", "content://media/old")
        val store = OpenSettingsStore(kv)
        assertFalse(store.loadProfile("content://media/old")!!.conversionEnabled)
        val a = OpenResumeEntry(uri = "content://media/a", conversionEnabled = true,
            convergence = .72f, temporalSmooth = false, swapped = true, strength = .3f)
        store.save(a)
        store.save(OpenResumeEntry(uri = "content://media/b", layoutOverride = SourceLayout.HALF_TOP_BOTTOM))
        val reopened = OpenSettingsStore(kv)
        val first = reopened.loadProfile(a.uri)!!
        assertTrue(first.conversionEnabled && first.swapped)
        assertFalse(first.temporalSmooth)
        assertEquals(.72f, first.convergence, 0f)
        val second = reopened.load()!!
        assertEquals(SourceLayout.HALF_TOP_BOTTOM, second.layoutOverride)
        assertFalse(second.conversionEnabled)
        assertNull(reopened.loadProfile("content://media/new"))
        reopened.clear()
        assertNull(reopened.loadProfile(a.uri))
    }

    @Test fun timingsUseOnlyTheLastThirtyFreshInferences() {
        val window = InferenceWindow()
        repeat(30) { window.add(it * 100L, it.toLong()) }
        val stats = window.add(3000L, 30)
        assertEquals(15L, stats.p50Ms)
        assertEquals(29L, stats.p95Ms)
        assertEquals(10f, stats.depthFps, 0f)
        window.clear()
        assertEquals(0f, window.add(5000, 2).depthFps, 0f)
    }
}
