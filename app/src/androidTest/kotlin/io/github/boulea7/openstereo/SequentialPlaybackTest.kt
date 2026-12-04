package io.github.boulea7.openstereo

import io.github.boulea7.openstereo.media.openStreamingVideo
import io.github.boulea7.openstereo.stereo.StereoConverter

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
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
import kotlin.math.abs
import kotlin.math.ceil

@RunWith(AndroidJUnit4::class)
class SequentialPlaybackTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun now() = SystemClock.elapsedRealtimeNanos()
    private fun ms(nanos: Long) = nanos / 1_000_000.0

    private data class Frame(val width: Int, val height: Int, val pixels: IntArray)

    private fun read(bitmap: Bitmap): Frame {
        try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            return Frame(width, height, pixels)
        } finally {
            bitmap.recycle()
        }
    }

    private fun summarize(times: List<Double>): JSONObject {
        val ordered = times.sorted()
        val middle = ordered.size / 2
        val median = if (ordered.size % 2 == 0) (ordered[middle - 1] + ordered[middle]) / 2 else ordered[middle]
        return JSONObject().put("meanMs", ordered.average()).put("medianMs", median)
            .put("p95Ms", ordered[ceil(ordered.size * .95).toInt() - 1])
    }

    // The bundled 480×270 motion study has a green sphere in front of an orange sphere.
    // Their measured centroids distinguish colour-channel errors, mirroring, and stale seek frames.
    private fun centers(frame: Frame): DoubleArray {
        assertEquals(384, frame.width)
        assertEquals(216, frame.height)
        val totals = Array(2) { IntArray(3) }
        for (y in 2 until frame.height step 4) for (x in 2 until frame.width step 4) {
            val color = frame.pixels[y * frame.width + x]
            val r = Color.red(color)
            val g = Color.green(color)
            val b = Color.blue(color)
            val group = when {
                g - r > 35 && b - r > 25 -> 0
                r - g > 25 && g - b > 22 -> 1
                else -> continue
            }
            totals[group][0] += x
            totals[group][1] += y
            totals[group][2]++
        }
        return DoubleArray(4) { i ->
            val samples = totals[i / 2]
            if (samples[2] > 150) samples[i % 2].toDouble() / samples[2] else -1.0
        }
    }

    private fun referenceFrames(context: Context, sample: Uri, times: List<Long>): List<Frame> {
        val reader = MediaMetadataRetriever()
        try {
            checkNotNull(context.contentResolver.openAssetFileDescriptor(sample, "r")).use {
                reader.setDataSource(it.fileDescriptor, it.startOffset, it.declaredLength)
            }
            return times.map { time ->
                read(checkNotNull(reader.getScaledFrameAtTime(time * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 384, 216)))
            }
        } finally {
            reader.release()
        }
    }

    private fun meanColourDelta(actual: Frame, reference: Frame): Double {
        assertEquals(reference.width, actual.width)
        assertEquals(reference.height, actual.height)
        var differences = 0L
        var channels = 0
        for (y in 6 until actual.height step 12) for (x in 6 until actual.width step 12) {
            val index = y * actual.width + x
            val a = actual.pixels[index]
            val b = reference.pixels[index]
            differences += abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))
            channels += 3
        }
        return differences.toDouble() / channels
    }

    @Test fun streamsNativeSampleAtDefaultStrength() {
        val context = instrumentation.targetContext
        assertEquals(Application::class.java, context.applicationContext.javaClass)
        val uri = Uri.parse("android.resource://${context.packageName}/raw/sample_motion")
        val started = now()
        val stream = openStreamingVideo(context, uri)
        try {
            val first = read(stream.frame(0, 640))
            assertEquals(480, first.width)
            assertEquals(270, first.height)
            StereoConverter.convert(first.pixels, first.width, first.height, .45f, false)
            val warm = now()
            val frameTimes = mutableListOf<Double>()
            val decodeTimes = mutableListOf<Double>()
            val synthTimes = mutableListOf<Double>()
            val hashes = mutableSetOf<Int>()
            var minDifferent = Int.MAX_VALUE
            val count = 48
            val wallStart = now()
            for (i in 1..count) {
                val t = now()
                val bitmap = stream.frame((i * 1000L + 12) / 24, 640)
                val decoded = now()
                val input = read(bitmap)
                val stereo = StereoConverter.convert(input.pixels, input.width, input.height, .45f, false)
                val output = Bitmap.createBitmap(stereo, 2 * input.width, input.height, Bitmap.Config.ARGB_8888)
                output.recycle()
                val ready = now()
                frameTimes.add(ms(ready - t))
                decodeTimes.add(ms(decoded - t))
                synthTimes.add(ms(ready - decoded))
                hashes.add(input.pixels.contentHashCode())
                var different = 0
                for (y in 2 until input.height step 8) for (x in 2 until input.width step 8) {
                    val p = y * 2 * input.width + x
                    if (stereo[p] != stereo[p + input.width]) different++
                }
                minDifferent = minOf(minDifferent, different)
            }
            val wall = ms(now() - wallStart)
            val metrics = JSONObject().put("sample", "sequential_native_motion").put("width", first.width)
                .put("height", first.height).put("maxEdge", 640).put("strength", .45).put("frames", count)
                .put("uniqueFrames", hashes.size).put("minDifferentEyeSamples", minDifferent)
                .put("openAndWarmMs", ms(warm - started)).put("decode", summarize(decodeTimes))
                .put("pixelsAndSynthesis", summarize(synthTimes)).put("decodeAndSynthesis", summarize(frameTimes))
                .put("wallMs", wall).put("pipelineFramesPerSecond", count * 1000.0 / wall)
                .put("met24InThisRun", wall <= count * 1000.0 / 24).put("spatialPresentationMeasured", false)
            instrumentation.sendStatus(2, Bundle().apply { putString("stereo_metrics", metrics.toString()) })
            assertTrue("Default playback did not decode changing frames", hashes.size >= 44)
            assertTrue("Default playback produced no binocular difference", minDifferent > 0)
        } finally {
            stream.close()
        }
    }

    @Test fun streams36ConsecutiveFramesThenSeeksAndReopens() {
        val context = instrumentation.targetContext
        assertEquals(Application::class.java, context.applicationContext.javaClass)
        val uri = Uri.parse("android.resource://${context.packageName}/raw/sample_motion")
        val openedAt = now()
        val stream = openStreamingVideo(context, uri)
        val opened = now()
        val seekTimes = listOf(200L, 1500L)
        val metrics = JSONObject().put("sample", "sequential_bundled_video").put("width", 384).put("height", 216)
        val initial: Frame
        val seeks: List<Frame>
        try {
            initial = read(stream.frame(0, 384))
            val firstDecoded = now()
            // Warm the same converter used by the measured loop. Codec and converter startup are reported separately.
            StereoConverter.convert(initial.pixels, initial.width, initial.height, .75f, false)
            metrics.put("openMs", ms(opened - openedAt)).put("firstFrameMs", ms(firstDecoded - opened))
                .put("firstConversionMs", ms(now() - firstDecoded))

            val count = 36
            val hashes = mutableSetOf<Int>()
            val decodeTimes = mutableListOf<Double>()
            val synthTimes = mutableListOf<Double>()
            val totalTimes = mutableListOf<Double>()
            var minDifferentSamples = Int.MAX_VALUE
            val wallStart = now()
            for (i in 1..count) {
                // The original VP9 resource runs at 24 fps. Round its timestamps to the nearest millisecond.
                val frameStart = now()
                val bitmap = stream.frame((i * 1000L + 12) / 24, 384)
                val decoded = now()
                val input = read(bitmap)
                val pair = StereoConverter.convert(input.pixels, input.width, input.height, .75f, false)
                val preview = Bitmap.createBitmap(pair, 2 * input.width, input.height, Bitmap.Config.ARGB_8888)
                preview.recycle()
                val converted = now()
                decodeTimes.add(ms(decoded - frameStart))
                synthTimes.add(ms(converted - decoded))
                totalTimes.add(ms(converted - frameStart))
                hashes.add(input.pixels.contentHashCode())
                var different = 0
                for (y in 2 until input.height step 5) for (x in 2 until input.width step 5) {
                    val p = y * 2 * input.width + x
                    if (pair[p] != pair[p + input.width]) different++
                }
                minDifferentSamples = minOf(minDifferentSamples, different)
            }
            val wall = ms(now() - wallStart)
            metrics.put("frames", count).put("uniqueFrames", hashes.size).put("minDifferentEyeSamples", minDifferentSamples)
                .put("decode", summarize(decodeTimes)).put("pixelsAndSynthesis", summarize(synthTimes))
                .put("decodeAndSynthesis", summarize(totalTimes)).put("wallMs", wall)
                .put("pipelineFramesPerSecond", count * 1000.0 / wall).put("met24InThisRun", wall <= count * 1000.0 / 24)
            // Return from the end of the timed section to 0.2s, then jump forward to 1.5s.
            seeks = seekTimes.map { read(stream.frame(it, 384)) }
        } finally {
            stream.close()
        }

        val reopened = openStreamingVideo(context, uri)
        val restart = try { read(reopened.frame(0, 384)) } finally { reopened.close() }
        val references = referenceFrames(context, uri, listOf(0L) + seekTimes)
        val startDelta = meanColourDelta(initial, references[0])
        val restartDelta = meanColourDelta(initial, restart)
        val seekDeltas = seeks.indices.map { meanColourDelta(seeks[it], references[it + 1]) }
        val positions = seeks.map(::centers)
        metrics.put("firstFrameReferenceColourMAE", startDelta).put("reopenColourMAE", restartDelta)
            .put("seek200msReferenceColourMAE", seekDeltas[0]).put("seek1500msReferenceColourMAE", seekDeltas[1])
            .put("greenCenterXAt200ms", positions[0][0]).put("greenCenterXAt1500ms", positions[1][0])
        instrumentation.sendStatus(2, Bundle().apply { putString("stereo_metrics", metrics.toString()) })

        assertTrue("Too few distinct frames for the moving 24 fps source", metrics.getInt("uniqueFrames") >= 32)
        assertTrue("Stereoscopic output did not change between the two eyes", metrics.getInt("minDifferentEyeSamples") > 20)
        assertTrue("First or reopened frame lost sample colours", startDelta < 12 && restartDelta < 4)
        // Some Android retrievers seek this VP9 file to a coarser presentation time. Use independent
        // FFmpeg-decoded centroids for timing and use the system retriever for a colour sanity check.
        assertTrue("Seek did not preserve the sample's colours", seekDeltas.all { it < 26 })
        for ((i, expectedX) in listOf(46.3, 295.9).withIndex()) {
            val c = positions[i]
            assertEquals("Green sphere x at ${seekTimes[i]} ms", expectedX, c[0], 15.0)
            assertEquals("Green sphere y at ${seekTimes[i]} ms", 140.0, c[1], 9.0)
            assertEquals("Orange sphere x at ${seekTimes[i]} ms", 170.0, c[2], 10.0)
            assertEquals("Orange sphere y at ${seekTimes[i]} ms", 92.0, c[3], 10.0)
        }
    }
}
