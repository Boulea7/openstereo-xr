package io.github.boulea7.openstereo
import io.github.boulea7.openstereo.media.openStreamingVideo

import io.github.boulea7.openstereo.app.Phase
import io.github.boulea7.openstereo.app.ports.AudioPortFactory
import io.github.boulea7.openstereo.audio.MovieAudio
import io.github.boulea7.openstereo.audio.createMovieAudio
import io.github.boulea7.openstereo.depth.DepthMode

import android.app.Application
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/** All real playback in this suite uses MovieAudio's zero-volume, no-system-focus policy. */
@RunWith(AndroidJUnit4::class)
class AudioSyncTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val markerMs = listOf(750, 2000, 3250)
    private val frequencies = listOf(392, 494, 587)
    private fun sample(name: String) = Uri.parse("android.resource://${context.packageName}/raw/$name")

    private fun <T> onMain(block: () -> T): T {
        val task = FutureTask(Callable { block() })
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    private fun send(name: String, data: JSONObject) {
        data.put("sample", name)
        instrumentation.sendStatus(2, Bundle().apply { putString("stereo_metrics", data.toString()) })
    }

    private fun lamp(bitmap: Bitmap, eyeWidth: Int, index: Int): Int {
        val x = ((31 + 18 * index) * eyeWidth / 480.0).toInt()
        val y = (29 * bitmap.height / 270.0).toInt()
        var sum = 0
        for (dy in -1..1) for (dx in -1..1) sum += Color.green(bitmap.getPixel(x+dx, y+dy))
        return sum / 9
    }

    private class Energy {
        val squares = DoubleArray(450)
        val counts = IntArray(450)
        val crossings = IntArray(450)
        private var previous = 0.0
        fun add(tUs: Long, v: Double) {
            if (tUs >= 0 && tUs / 10_000 < counts.size) {
                val b = (tUs / 10_000).toInt()
                squares[b] += v*v
                counts[b]++
                if (previous < 0 && v >= 0) crossings[b]++
            }
            previous = v
        }
        fun rms(i: Int) = if (counts[i] == 0) 0.0 else sqrt(squares[i] / counts[i])
    }

    // Android decoder output is read into memory. No AudioTrack, output sink or audio-focus request is created here.
    private fun decodedAudio(uri: Uri): Energy {
        val out = Energy()
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r")).use {
                ex.setDataSource(it.fileDescriptor, it.startOffset, it.declaredLength)
            }
            val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            ex.selectTrack(track)
            val source = ex.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(checkNotNull(source.getString(MediaFormat.KEY_MIME)))
            codec = decoder
            decoder.configure(source, null, null, 0)
            decoder.start()
            var format = source
            var inputEos = false
            var outputEos = false
            val info = MediaCodec.BufferInfo()
            val deadline = SystemClock.elapsedRealtime() + 7_000
            while (!outputEos && SystemClock.elapsedRealtime() < deadline) {
                if (!inputEos) {
                    val index = decoder.dequeueInputBuffer(1_000)
                    if (index >= 0) {
                        val packet = checkNotNull(decoder.getInputBuffer(index))
                        packet.clear()
                        val bytes = ex.readSampleData(packet, 0)
                        if (bytes < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEos = true
                        } else {
                            decoder.queueInputBuffer(index, 0, bytes, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, 1_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = decoder.outputFormat
                if (index >= 0) {
                    try {
                        val buffer = checkNotNull(decoder.getOutputBuffer(index)).duplicate().order(ByteOrder.nativeOrder())
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                        check(encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_PCM_FLOAT)
                        val stride = channels * if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
                        var n = 0
                        while (buffer.remaining() >= stride) {
                            val pos = buffer.position()
                            val value = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) buffer.float.toDouble() else buffer.short / 32768.0
                            out.add(info.presentationTimeUs + n++ * 1_000_000L / rate, value)
                            buffer.position(pos + stride)
                        }
                    } finally { decoder.releaseOutputBuffer(index, false) }
                    outputEos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                }
            }
            check(outputEos) { "Timed out decoding the calibration audio into memory" }
        } finally {
            codec?.release()
            ex.release()
        }
        return out
    }

    @Test fun decodedPcmBeatsMatchEncodedLightMarkers() {
        val uri = sample("sample_sync")
        val energy = decodedAudio(uri)
        val observations = JSONArray()
        val stream = openStreamingVideo(context, uri)
        try {
            for ((i, expected) in markerMs.withIndex()) {
                val startFrame = (expected * 24 / 1000) - 2
                val bright = mutableListOf<Long>()
                for (n in startFrame..startFrame + 6) {
                    val time = n * 1000L / 24 + 2
                    val b = stream.frame(time, 480)
                    try { if (lamp(b, b.width, i) > 175) bright.add(time) } finally { b.recycle() }
                }
                val bins = ((expected - 80) / 10..(expected + 190) / 10).filter { energy.rms(it) > .016 }
                check(bright.isNotEmpty() && bins.isNotEmpty()) { "Missing audio or video marker $i" }
                val audioStart = bins.first() * 10
                val toneBins = bins.drop(2).dropLast(2)
                val hz = toneBins.sumOf { energy.crossings[it] } / (toneBins.size * .01)
                val error = audioStart - bright.first()
                observations.put(JSONObject().put("expectedMs", expected).put("soundStartMs", audioStart)
                    .put("visibleStartMs", bright.first()).put("offsetMs", error).put("activePcmMs", bins.size * 10)
                    .put("visibleFrames", bright.size).put("frequencyHz", hz))
                assertEquals("Expected three bright source frames", 3, bright.size)
                assertTrue("Audio and video marker $i drifted", abs(error) <= 45)
                assertTrue("Unexpected tone duration", bins.size in 9..17)
                assertEquals("Unexpected marker pitch", frequencies[i].toDouble(), hz, 30.0)
            }
        } finally { stream.close() }
        send("decoded_av_markers", JSONObject().put("markers", observations).put("audioOutputCreated", false))
    }

    private data class State(val frame: Bitmap?, val videoMs: Long, val audioMs: Long?, val playing: Boolean,
        val hasAudio: Boolean, val muted: Boolean, val preparing: Boolean, val notice: Boolean)

    private fun state(v: LegacyViewerFacade): State = onMain {
        check(v.controller.state.value.phase != Phase.ERROR) {
            "Video stopped while exercising the soundtrack: ${v.error}"
        }
        State(v.frame, v.positionMs, v.audioPositionMs(), v.playing, v.hasAudio, v.muted, v.preparingModel, v.audioNotice != null)
    }

    private fun until(v: LegacyViewerFacade, timeoutMs: Long = 6_000, condition: (State) -> Boolean): State {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var observation = state(v)
        while (!condition(observation) && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(7)
            observation = state(v)
        }
        check(condition(observation)) { "Timed out waiting for audio/video state: video=${observation.videoMs}, audio=${observation.audioMs}, playing=${observation.playing}, track=${observation.hasAudio}" }
        return observation
    }

    private var audioServiceLookups = 0

    private fun realAudio(ctx: Context, interrupted: (Long) -> Unit, ended: (Long) -> Unit): MovieAudio {
        val guarded = object : ContextWrapper(ctx) {
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? {
                if (name == Context.AUDIO_SERVICE) {
                    audioServiceLookups++
                    throw AssertionError("Forced-silent transport must not look up AudioManager or request focus")
                }
                return super.getSystemService(name)
            }
        }
        return createMovieAudio(guarded, forceSilent = true, onInterrupted = interrupted, onEnded = ended)
    }

    private fun withViewer(ctx: Context = context, factory: MovieAudioFactory = ::realAudio, block: (LegacyViewerFacade) -> Unit) {
        assertEquals(Application::class.java, context.applicationContext.javaClass)
        // 迁移桥：旧 MovieAudioFactory 产出 vendored MovieAudio，包成 WP4 AudioPort。
        val audioFactory = AudioPortFactory {
            lateinit var port: MovieAudioPort
            val movie = factory(
                ctx,
                { time -> port.onInterrupted?.invoke(time) },
                { time -> port.onEnded?.invoke(time) },
            )
            port = MovieAudioPort(movie)
            port
        }
        val v = onMain { newLegacyViewer(ctx, audioFactory = audioFactory) }
        try { block(v) } finally { onMain { v.leavePlayback(); v.releasePlayback() } }
    }

    @Test fun silentPlatformClockTracksPublishedFramesAndControls() = withViewer { v ->
        onMain { v.open(sample("sample_sync"), true, "Sync"); v.enterPlayback() }
        val first = until(v) { it.frame != null && it.audioMs != null && it.hasAudio }
        val offsets = mutableListOf<Long>()
        val observedMarkers = sortedSetOf<Int>()
        var previous: Bitmap? = null
        val deadline = SystemClock.elapsedRealtime() + 6_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val p = state(v)
            val b = p.frame
            val clock = p.audioMs
            if (b != null && b !== previous && clock != null) {
                previous = b
                offsets.add(clock - p.videoMs)
                for (i in markerMs.indices) if (lamp(b, b.width / 2, i) > 175 && clock in (markerMs[i]-85).toLong()..(markerMs[i]+290).toLong()) observedMarkers.add(i)
            }
            if (p.videoMs >= 2_300) break
            SystemClock.sleep(5)
        }
        val beforePause = onMain { val old = v.frame; v.togglePlay(); old }
        val frozen = until(v) { !it.playing && it.audioMs == null && it.frame != null && it.frame !== beforePause }
        SystemClock.sleep(120)
        assertEquals("Paused video advanced", frozen.videoMs, state(v).videoMs)
        onMain { v.seek(1_900) }
        val seeked = until(v) { !it.playing && abs(it.videoMs - 1_900) <= 20 }
        onMain { v.togglePlay() }
        val resumed = until(v) { it.audioMs != null && it.audioMs in 1_850L..2_550L && it.videoMs >= 1_900 }
        onMain { v.toggleMute() }
        assertTrue(until(v) { it.muted }.muted)
        onMain { v.toggleMute() }
        until(v) { !it.muted && it.audioMs != null }
        onMain { v.leavePlayback() }
        val background = until(v) { it.audioMs == null }
        SystemClock.sleep(120)
        assertEquals("Background video advanced", background.videoMs, state(v).videoMs)
        onMain { v.enterPlayback() }
        val foreground = until(v) { it.audioMs != null && it.frame != null && it.videoMs > background.videoMs }
        val ordered = offsets.sorted()
        assertTrue("Too few paired clock/frame observations", ordered.size >= 15)
        val absolute = ordered.map { abs(it) }.sorted()
        val p95 = absolute[ceil(absolute.size * .95).toInt() - 1]
        send("silent_player_controller", JSONObject().put("firstVideoMs", first.videoMs).put("firstAudioMs", first.audioMs)
            .put("pairedFrames", ordered.size).put("medianSignedAudioMinusVideoMs", ordered[ordered.size/2])
            .put("p95AbsoluteAudioMinusVideoMs", p95).put("matchedVisualMarkers", JSONArray(observedMarkers.toList()))
            .put("pausedVideoMs", frozen.videoMs).put("seekedMs", seeked.videoMs).put("resumedAudioMs", resumed.audioMs)
            .put("backgroundMs", background.videoMs).put("foregroundAudioMs", foreground.audioMs).put("forcedSilent", true)
            .put("audioServiceLookups", audioServiceLookups))
        assertTrue("Two distinct light markers should align with the silent audio clock", observedMarkers.containsAll(listOf(0,1)))
        assertTrue("Published frames diverged from the platform audio clock", p95 < 220)
    }

    @Test fun coldModelHoldsTheAudioClockAtTheBeginning() = withViewer { v ->
        onMain { v.selectDepthMode(DepthMode.MODEL); v.open(sample("sample_sync"), true, "Sync"); v.enterPlayback() }
        var sawPreparing = false
        var leakedActiveClock = false
        var first: State? = null
        var second: State? = null
        val start = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - start < 14_000) {
            val p = state(v)
            if (p.preparing && p.frame == null) { sawPreparing = true; if ((p.audioMs ?: 0) > 60) leakedActiveClock = true }
            if (p.frame != null && p.audioMs != null) {
                if (first == null) first = p else if (p.frame !== first.frame) { second = p; break }
            }
            SystemClock.sleep(6)
        }
        val one = checkNotNull(first)
        val two = checkNotNull(second)
        val advanced = until(v, 6_000) { it.frame != null && it.videoMs >= 200 && (it.audioMs ?: -1L) >= 200 }
        val advancingAudio = checkNotNull(advanced.audioMs)
        send("audio_neural_start", JSONObject().put("sawPreparation", sawPreparing).put("clockAdvancedDuringPreparation", leakedActiveClock)
            .put("firstVideoMs", one.videoMs).put("firstAudioMs", one.audioMs).put("secondVideoMs", two.videoMs).put("secondAudioMs", two.audioMs)
            .put("firstAdvancingVideoMs", advanced.videoMs).put("firstAdvancingAudioMs", advancingAudio)
            .put("wallToAdvancingPairMs", SystemClock.elapsedRealtime() - start))
        assertTrue(sawPreparing && !leakedActiveClock)
        assertTrue(one.videoMs < 250 && (one.audioMs ?: Long.MAX_VALUE) < 350)
        assertTrue(two.videoMs - one.videoMs in 0L..499L)
        assertTrue("After warmup the sound clock and video must both advance together", abs(advancingAudio - advanced.videoMs) < 400)
    }

    @Test fun deniedFocusPausesUntilUserMutesAndSilentMediaDoesNotAcquireAudio() {
        var attempts = 0
        var preparations = 0
        val denial: MovieAudioFactory = { _, _, _ -> object : MovieAudio {
            private var userMuted = false
            private var playingFrom: Long? = null
            private var startedAt = 0L
            override fun prepare(uri: Uri, onReady: (Boolean) -> Unit) { preparations++; onReady(true) }
            override fun play(atMs: Long): Boolean {
                attempts++
                if (!userMuted) return false
                playingFrom = atMs
                startedAt = SystemClock.elapsedRealtime()
                return true
            }
            override fun seekTo(positionMs: Long) = Unit
            override fun setMuted(muted: Boolean) { userMuted = muted }
            override fun pause() { playingFrom = null }
            override fun positionMs() = playingFrom?.let { it + SystemClock.elapsedRealtime() - startedAt }
            override fun close() { playingFrom = null }
        } }
        withViewer(factory = denial) { v ->
            onMain { v.open(sample("sample_sync"), true, "Sync"); v.enterPlayback() }
            val unavailable = until(v) { !it.playing && it.audioMs == null && it.notice }
            val deniedAttempts = attempts
            val prepared = preparations
            assertTrue("The sound-capable movie must reach the denied start branch", deniedAttempts == 1 && prepared == 1)
            SystemClock.sleep(120)
            assertEquals("Should not retry after focus denial", deniedAttempts, attempts)
            onMain { v.toggleMute() }
            val continued = until(v) { it.muted && it.playing && it.videoMs >= 600 }
            val afterMuted = attempts
            onMain { v.useSample(true) }
            val silent = until(v) { !it.hasAudio && it.frame != null && it.videoMs >= 500 }
            val duration = onMain { v.durationMs.also { v.seek(it - 100) } }
            val finished = until(v) { !it.playing && it.videoMs >= duration }
            onMain { v.setDepthStrength(.3f) }
            val adjusted = until(v) { !it.playing && it.frame != null && it.frame !== finished.frame }
            send("audio_denied_and_silent", JSONObject().put("simulatedDeniedStarts", deniedAttempts)
                .put("videoMsAtRejection", unavailable.videoMs).put("notified", unavailable.notice)
                .put("videoMsAfterUserMuted", continued.videoMs)
                .put("silentVideoMs", silent.videoMs).put("silentPrepareCalls", preparations - prepared)
                .put("silentPlayCalls", attempts - afterMuted).put("durationMs", duration)
                .put("adjustedAfterEndMs", adjusted.videoMs).put("realFocusCalls", 0))
            assertEquals("A movie without an audio track must not open or start an audio player", prepared, preparations)
            assertEquals(afterMuted, attempts)
            assertTrue(silent.audioMs == null)
            assertEquals("Changing strength after natural completion must keep the last frame", duration, adjusted.videoMs)
        }
    }

    @Test fun brokenAudioSampleDescriptionPreservesVideo() {
        // Keep the video samples and all MP4 timing intact. Remove both audio codec identifiers:
        // demuxers can still recover AAC from the ES descriptor if only the sample-entry tag changes.
        val bytes = context.resources.openRawResource(R.raw.sample_sync).use { it.readBytes() }
        for ((source, replacement) in listOf("mp4a" to "zzqa", "esds" to "free")) {
            val tag = source.toByteArray(Charsets.US_ASCII)
            val entries = (0..bytes.size-tag.size).filter { i -> tag.indices.all { j -> bytes[i+j] == tag[j] } }
            assertEquals("Expected one audio $source tag", 1, entries.size)
            replacement.toByteArray(Charsets.US_ASCII).copyInto(bytes, entries.single())
        }
        val temporary = File.createTempFile("qa-local-track-", ".mp4", context.cacheDir)
        try {
            temporary.writeBytes(bytes)
            val authority = "io.github.boulea7.openstereo.test.audio-document"
            val uri = Uri.parse("content://$authority/corrupt-audio.mp4")
            val provider = object : ContentProvider() {
                override fun onCreate() = true
                override fun getType(request: Uri) = "video/mp4"
                override fun openFile(request: Uri, mode: String): ParcelFileDescriptor {
                    check(request == uri && mode == "r")
                    return ParcelFileDescriptor.open(temporary, ParcelFileDescriptor.MODE_READ_ONLY)
                }
                override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
                override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Read only")
                override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = error("Read only")
                override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = error("Read only")
            }
            provider.attachInfo(context, ProviderInfo().apply { this.authority = authority })
            val resolver = ContentResolver.wrap(provider)
            val local = object : ContextWrapper(context) {
                override fun getContentResolver() = resolver
                override fun getApplicationContext(): Context = this
            }
            withViewer(local) { v ->
                onMain { v.open(uri, true, "QA damaged audio"); v.enterPlayback() }
                val observed = until(v) { it.frame != null && it.videoMs >= 750 }
                send("corrupt_audio_video_continues", JSONObject().put("sourceMs", observed.videoMs)
                    .put("platformReportsAudio", observed.hasAudio).put("activeAudioClock", observed.audioMs != null)
                    .put("notified", observed.notice).put("eyeWidth", observed.frame!!.width / 2))
                assertTrue("Damaged audio must not leave an active soundtrack", observed.audioMs == null)
            }
        } finally { temporary.delete() }

        var failedPrepares = 0
        val unsupported: MovieAudioFactory = { ctx, interrupted, ended -> object : MovieAudio by realAudio(ctx, interrupted, ended) {
            override fun prepare(uri: Uri, onReady: (Boolean) -> Unit) { failedPrepares++; onReady(false) }
            override fun play(atMs: Long): Boolean = error("Unusable audio track was started")
        } }
        withViewer(factory = unsupported) { v ->
            onMain { v.open(sample("sample_sync"), true, "Unsupported audio"); v.enterPlayback() }
            val silent = until(v) { it.hasAudio && it.notice && it.audioMs == null && it.videoMs >= 600 }
            send("recognized_unplayable_audio", JSONObject().put("simulatedUnsupportedPrepareCalls", failedPrepares)
                .put("fallbackVideoMs", silent.videoMs).put("notified", silent.notice).put("realFocusCalls", 0))
            assertEquals(1, failedPrepares)
        }
    }
}
