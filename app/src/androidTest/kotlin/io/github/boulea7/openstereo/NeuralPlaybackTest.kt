package io.github.boulea7.openstereo

import io.github.boulea7.openstereo.depth.DepthMode
import io.github.boulea7.openstereo.depth.FrameDepth
import io.github.boulea7.openstereo.media.openMedia

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NeuralPlaybackTest {
    @Test fun refreshesVideoDepthWhileFramesContinue() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertEquals(Application::class.java, context.applicationContext.javaClass)
        val sample = Uri.parse("android.resource://${context.packageName}/raw/sample_motion")
        val frames = mutableListOf<Bitmap>()
        try {
            // Decode outside the timed section so the observation isolates the production depth scheduler.
            openMedia(context, sample, true).use { source ->
                for (time in listOf(0L, 250L, 500L, 750L, 1000L, 1250L, 1500L, 1750L)) {
                    frames += source.frame(time, 320)
                }
            }
            FrameDepth(context).use { depth ->
                val start = SystemClock.elapsedRealtimeNanos()
                val first = depth.forFrame(frames.first(), 0L, true)
                val firstMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                assertEquals(frames.first().width * frames.first().height, first.size)
                assertTrue(first.max() - first.min() > .25f)
                val hashes = mutableSetOf(first.contentHashCode())
                val latencies = mutableListOf<Double>()
                val end = SystemClock.elapsedRealtime() + 4_000
                var index = 0
                do {
                    SystemClock.sleep(42L)
                    index++
                    val t = index * 42L
                    val image = frames[(t / 250L).toInt().coerceAtMost(frames.lastIndex)]
                    val before = SystemClock.elapsedRealtimeNanos()
                    val relative = depth.forFrame(image, t, true)
                    latencies += (SystemClock.elapsedRealtimeNanos() - before) / 1_000_000.0
                    assertEquals(image.width * image.height, relative.size)
                    hashes += relative.contentHashCode()
                } while ((index < 24 || hashes.size < 2) && SystemClock.elapsedRealtime() < end)

                depth.reset()
                val reloaded = depth.forFrame(frames.last(), 0L, true)
                val difference = first.indices.sumOf { kotlin.math.abs(first[it] - reloaded[it]).toDouble() } / first.size
                val ordered = latencies.sorted()
                val metrics = JSONObject().put("sample", "asynchronous_video_depth")
                    .put("width", frames.first().width).put("height", frames.first().height)
                    .put("initialEngineAndEstimateMs", firstMs).put("previewCalls", latencies.size)
                    .put("uniqueDepthMaps", hashes.size).put("reopenedRelativeMeanDifference", difference)
                    .put("cachedOrScheduleMedianMs", ordered[ordered.size / 2])
                    .put("cachedOrScheduleP95Ms", ordered[kotlin.math.ceil(ordered.size * .95).toInt() - 1])
                    .put("cachedOrScheduleMaxMs", ordered.last())
                instrumentation.sendStatus(2, Bundle().apply { putString("stereo_metrics", metrics.toString()) })
                assertTrue("No change in inferred depth on the moving sample", hashes.size >= 2)
                assertTrue("A source reset reused depth from the old scene", difference > .01)
            }
        } finally {
            frames.forEach { it.recycle() }
        }
    }
}
