package io.github.boulea7.openstereo

import io.github.boulea7.openstereo.depth.DepthMode

import android.app.Application
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import kotlin.math.ceil

/** Observes the production controller's main-thread publications. No Activity or spatial surface is opened. */
@RunWith(AndroidJUnit4::class)
class AdaptivePlaybackTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun <T> onMain(read: () -> T): T {
        val task = FutureTask(Callable { read() })
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    private data class Pulse(
        val atNs: Long, val bitmap: Bitmap?, val sourceMs: Long, val duration: Long,
        val playing: Boolean, val preparing: Boolean,
    )

    private fun observe(controller: LegacyViewerFacade): Pulse = onMain {
        check(controller.error == null) { "Controller reported a playback error." }
        Pulse(SystemClock.elapsedRealtimeNanos(), controller.frame, controller.positionMs,
            controller.durationMs, controller.playing, controller.preparingModel)
    }

    private inline fun withController(model: Boolean, block: (LegacyViewerFacade, Long) -> Unit) {
        val context = instrumentation.targetContext
        assertEquals(Application::class.java, context.applicationContext.javaClass)
        val controller = onMain { newLegacyViewer(context) }
        try {
            val start = onMain {
                val began = SystemClock.elapsedRealtimeNanos()
                if (model) {
                    check(controller.modelAvailable)
                    controller.selectDepthMode(DepthMode.MODEL)
                }
                controller.useSample(true)
                controller.enterPlayback()
                began
            }
            block(controller, start)
        } finally {
            onMain { controller.leavePlayback(); controller.releasePlayback() }
        }
    }

    private fun ms(nanos: Long) = nanos / 1_000_000.0

    private fun send(metrics: JSONObject) {
        instrumentation.sendStatus(2, Bundle().apply { putString("stereo_metrics", metrics.toString()) })
    }

    // Compare relative sample positions, so consecutive newly allocated bitmaps with repeated content are observable.
    private fun fingerprint(bitmap: Bitmap): Int {
        var hash = 17
        val eye = bitmap.width / 2
        for (y in 1..12) for (x in 1..20) {
            hash = 31 * hash + bitmap.getPixel(x * eye / 21, y * bitmap.height / 13)
        }
        return hash
    }

    @Test fun playsBundledClipThroughController() = withController(false) { controller, started ->
        val sourceTimes = mutableListOf<Long>()
        val arrivals = mutableListOf<Long>()
        val widths = sortedMapOf<Int, Int>()
        val hashes = mutableSetOf<Int>()
        var previous: Bitmap? = null
        var firstWidth = 0
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val p = observe(controller)
            val frame = p.bitmap
            if (frame != null && frame !== previous) {
                previous = frame
                val eye = frame.width / 2
                if (arrivals.isEmpty()) firstWidth = eye
                widths[eye] = (widths[eye] ?: 0) + 1
                arrivals.add(p.atNs)
                sourceTimes.add(p.sourceMs)
                hashes.add(fingerprint(frame))
            }
            if ((p.sourceMs >= 2_650 && arrivals.size >= 35) ||
                (p.duration > 0 && !p.playing && p.sourceMs >= p.duration)) break
            SystemClock.sleep(4)
        }
        assertTrue("No video publications reached the main thread", arrivals.size >= 2)
        val beforePause = previous
        val sourceAtPause = onMain {
            if (controller.playing) controller.togglePlay() else controller.seek(controller.positionMs)
            controller.positionMs
        }
        val pauseStart = SystemClock.elapsedRealtimeNanos()
        var paused: Pulse? = null
        while (ms(SystemClock.elapsedRealtimeNanos() - pauseStart) < 2500) {
            val p = observe(controller)
            val frame = p.bitmap
            if (!p.playing && frame != null && frame !== beforePause && frame.width / 2 == 480) {
                paused = p
                break
            }
            SystemClock.sleep(4)
        }
        val interval = arrivals.zipWithNext { a, b -> ms(b - a) }.sorted()
        val span = ms(arrivals.last() - arrivals.first())
        val mid = interval.size / 2
        val median = if (interval.size % 2 == 0) (interval[mid - 1] + interval[mid]) / 2 else interval[mid]
        val histogram = JSONObject()
        widths.forEach { (width, frames) -> histogram.put(width.toString(), frames) }
        val pausedFrame = paused?.bitmap
        send(JSONObject().put("sample", "controller_adaptive_playback").put("publishedFrames", arrivals.size)
            .put("distinctSampledContent", hashes.size).put("firstFrameMs", ms(arrivals.first() - started))
            .put("initialEyeWidth", firstWidth).put("eyeWidthHistogram", histogram)
            .put("publicationSpanMs", span).put("meanIntervalMs", interval.average()).put("medianIntervalMs", median)
            .put("p95IntervalMs", interval[ceil(interval.size * .95).toInt() - 1])
            .put("publishedFramesPerSecond", (arrivals.size - 1) * 1000.0 / span)
            .put("firstSourceMs", sourceTimes.first()).put("lastSourceMs", sourceTimes.last())
            .put("pausedEyeWidth", (pausedFrame?.width ?: 0) / 2).put("pausedHeight", pausedFrame?.height ?: 0)
            .put("pauseRefreshMs", paused?.let { ms(it.atNs - pauseStart) } ?: -1.0)
            .put("spatialPresentationMeasured", false))
        assertTrue("Expected at least 35 source images over the playback run", hashes.size >= 35)
        assertTrue("Playback position moved backwards", sourceTimes.zipWithNext().all { (a, b) -> b >= a })
        assertTrue("Sample did not advance far enough", sourceTimes.last() >= 2500)
        assertTrue("First publication may be the exact opener or a streaming frame", firstWidth in 1..480)
        assertTrue("Expected adaptive frames after the opener", widths.keys.any { it in 1..384 })
        assertEquals("Pause should restore native video dimensions", 270, pausedFrame?.height)
        assertEquals("Pause should preserve the selected time", sourceAtPause, paused?.sourceMs)
    }

    @Test fun modelPreparationKeepsPlaybackPosition() = withController(true) { controller, started ->
        var sawPreparation = false
        var first: Pulse? = null
        var second: Pulse? = null
        val deadline = SystemClock.elapsedRealtime() + 15_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val p = observe(controller)
            if (p.preparing) sawPreparation = true
            if (p.bitmap != null) {
                val prior = first
                if (prior == null) first = p
                else if (p.bitmap !== prior.bitmap) { second = p; break }
            }
            SystemClock.sleep(4)
        }
        send(JSONObject().put("sample", "controller_model_start").put("observedPreparing", sawPreparation)
            .put("firstFrameMs", first?.let { ms(it.atNs - started) } ?: -1.0)
            .put("firstSourceMs", first?.sourceMs ?: -1).put("secondSourceMs", second?.sourceMs ?: -1)
            .put("firstToSecondWallMs", if (first != null && second != null) ms(second.atNs - first.atNs) else -1.0))
        assertTrue("Preparation feedback was never observed", sawPreparation)
        val one = checkNotNull(first) { "No first neural video frame" }
        val two = checkNotNull(second) { "No second neural video frame" }
        assertTrue("Model preparation skipped the beginning", one.sourceMs in 0L..249L)
        assertTrue("Second source frame jumped across model initialization", (two.sourceMs - one.sourceMs) in 0L..499L)
    }
}
