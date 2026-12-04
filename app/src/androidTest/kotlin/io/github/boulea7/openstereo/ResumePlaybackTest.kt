package io.github.boulea7.openstereo
import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.audio.createMovieAudio
import io.github.boulea7.openstereo.app.ports.AudioPortFactory

import io.github.boulea7.openstereo.app.ports.CheckpointStore
import io.github.boulea7.openstereo.app.ports.android.PrefsCheckpointStore
import io.github.boulea7.openstereo.depth.DepthMode
import io.github.boulea7.openstereo.media.openMedia

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class ResumePlaybackTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun <T> main(action: () -> T): T {
        val task = FutureTask(Callable { action() })
        instrumentation.runOnMainSync(task)
        return task.get(10, TimeUnit.SECONDS)
    }

    private fun await(label: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 16_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(predicate)) return
            SystemClock.sleep(15)
        }
        fail("Timed out waiting for $label")
    }

    private fun report(label: String, data: JSONObject) {
        data.put("case", label).put("grantPolicy", "isolated fixture")
        instrumentation.sendStatus(2, Bundle().apply { putString("resume_metrics", data.toString()) })
    }

    /** Media, decoding and persistent preferences are real. Grant decisions use an isolated fixture policy. */
    private class Documents(private val app: Context) : Closeable {
        private val prefix = "resume-qa-" + UUID.randomUUID()
        private val folder = File(app.cacheDir, prefix).apply { check(mkdir()) }
        private val authority = "io.github.boulea7.openstereo.resume.fixture"
        private val prefs = mutableSetOf<String>()
        private val granted = mutableSetOf<Uri>()
        val faultEntered = CountDownLatch(1)
        val finishFault = CountDownLatch(1)
        private fun uri(name: String) = Uri.Builder().scheme("content").authority(authority).appendPath(name).build()
        val movie = uri("motion.webm")
        val sound = uri("sync.mp4")
        val photo = uri("targets.png")
        val depth = uri("depth.png")
        val broken = uri("unreadable.png")
        private lateinit var resolver: ContentResolver

        val context: Context by lazy {
            object : ContextWrapper(app) {
                override fun getApplicationContext(): Context = this
                override fun getContentResolver() = resolver
                override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                    val isolated = "$prefix-$name"
                    prefs.add(isolated)
                    return app.getSharedPreferences(isolated, mode)
                }
            }
        }

        init {
            for ((name, raw) in listOf("motion.webm" to R.raw.sample_motion, "sync.mp4" to R.raw.sample_sync)) {
                app.resources.openRawResource(raw).use { src ->
                    File(folder, name).outputStream().use { dst -> src.copyTo(dst) }
                }
            }
            writeImage("targets.png") { x, y ->
                when {
                    x in 62..94 && y in 28..97 -> Color.RED
                    x in 223..260 && y in 35..89 -> Color.CYAN
                    else -> Color.rgb(34, 43, 58)
                }
            }
            writeImage("depth.png") { x, _ -> if (x < WIDTH / 2) Color.WHITE else Color.BLACK }
            val provider = object : ContentProvider() {
                override fun onCreate() = true
                override fun getType(uri: Uri) = when (uri) {
                    movie -> "video/webm"
                    sound -> "video/mp4"
                    else -> "image/png"
                }

                override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                    if (mode != "r") throw FileNotFoundException()
                    if (uri == broken) {
                        faultEntered.countDown()
                        if (!finishFault.await(12, TimeUnit.SECONDS)) throw FileNotFoundException("fixture timeout")
                        throw FileNotFoundException("fixture unavailable")
                    }
                    if (uri !in listOf(movie, sound, photo, depth)) throw FileNotFoundException()
                    return ParcelFileDescriptor.open(File(folder, uri.lastPathSegment!!), ParcelFileDescriptor.MODE_READ_ONLY)
                }

                override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                    selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
                    val columns = projection?.map { it }?.toTypedArray() ?: arrayOf(OpenableColumns.DISPLAY_NAME)
                    return MatrixCursor(columns).apply {
                        addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) uri.lastPathSegment else null })
                    }
                }
                override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
                override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
            }
            provider.attachInfo(app, ProviderInfo().also { it.authority = authority })
            resolver = ContentResolver.wrap(provider)
        }

        private fun writeImage(name: String, color: (Int, Int) -> Int) {
            val pixels = IntArray(WIDTH * HEIGHT) { color(it % WIDTH, it / WIDTH) }
            val bmp = Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            try {
                File(folder, name).outputStream().use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bmp.recycle() }
        }

        fun hasGrant(uri: Uri) = synchronized(granted) { uri in granted }

        fun grant(uri: Uri) = synchronized(granted) { granted.add(uri) }

        fun clearGrants() = synchronized(granted) { granted.clear() }

        /** WP4 检查点端口：持久化走隔离 Context 的 SharedPreferences，授权走夹具集合。 */
        fun checkpointStore(): CheckpointStore {
            val delegate = PrefsCheckpointStore(context)
            return object : CheckpointStore {
                override fun load(): OpenResumeEntry? = delegate.load()
                override fun save(entry: OpenResumeEntry) = delegate.save(entry)
                override fun clear() = delegate.clear()
                override fun isUriAccessible(uri: String): Boolean = hasGrant(Uri.parse(uri))
            }
        }

        override fun close() {
            finishFault.countDown()
            prefs.forEach { app.deleteSharedPreferences(it) }
            folder.listFiles()?.forEach { it.delete() }
            folder.delete()
        }

        companion object {
            const val WIDTH = 320
            const val HEIGHT = 128
        }
    }

    private fun controller(d: Documents): LegacyViewerFacade = main {
        // 设备测试统一用 forceSilent 音频传输（不创建 AudioTrack / 不请求焦点）。
        val audioFactory = AudioPortFactory {
            lateinit var port: MovieAudioPort
            val movie = createMovieAudio(
                d.context,
                forceSilent = true,
                onInterrupted = { time -> port.onInterrupted?.invoke(time) },
                onEnded = { time -> port.onEnded?.invoke(time) },
            )
            port = MovieAudioPort(movie)
            port
        }
        newLegacyViewer(
            d.context,
            audioFactory = audioFactory,
            checkpointStore = d.checkpointStore(),
        ).also { facade ->
            facade.openHook = { uri, durable -> if (durable) d.grant(uri) }
            facade.forgetHook = { d.clearGrants() }
        }
    }

    private fun close(c: LegacyViewerFacade) = main { c.leavePlayback(); c.releasePlayback() }

    private fun open(c: LegacyViewerFacade, uri: Uri, durable: Boolean) {
        val previous = main { c.frame.also { c.openExternal(uri, persistableOffered = durable) } }
        await("decoded external document") {
            !c.loading && c.frame != null && c.frame !== previous && c.title == uri.lastPathSegment && c.error == null
        }
    }

    private fun withDocuments(block: (Documents) -> Unit) = Documents(instrumentation.targetContext).use(block)

    @Test fun changedSettingsAndPositionReturnPausedAfterClosingTheViewer() = withDocuments { d ->
        var c = controller(d)
        try {
            main { c.enterPlayback() }
            open(c, d.sound, true)
            await("durable sound movie") { c.hasAudio && c.durationMs > 1400L && c.recent?.uri == d.sound.toString() }
            val at = main { minOf(c.durationMs / 2, 1850L) }
            val beforeSeek = main {
                val previous = c.frame
                if (c.playing) c.togglePlay()
                if (!c.muted) c.toggleMute()
                c.selectDepthMode(DepthMode.QUICK)
                c.setDepthStrength(.72f)
                if (!c.swapped) c.swapEyes()
                if (!c.previewPair) c.togglePreviewPair()
                c.seek(at)
                previous
            }
            await("paused seek frame") { !c.playing && c.positionMs == at && c.frame != null && c.frame !== beforeSeek }
            close(c)
            c = controller(d)
            assertEquals(d.sound.toString(), main { c.recent?.uri })
            assertEquals(at, main { checkNotNull(c.recent).positionMs })
            main { c.enterPlayback(); c.resumeRecent() }
            await("restored paused movie") {
                !c.loading && c.title == d.sound.lastPathSegment && c.frame != null && !c.playing && c.positionMs == at
            }
            main {
                assertTrue(c.hasAudio && c.muted)
                assertTrue(c.swapped && c.previewPair)
                assertEquals(.72f, c.strength, .0001f)
                assertEquals(DepthMode.QUICK, c.depthMode)
            }
            SystemClock.sleep(250)
            assertEquals("restoring must wait for Play", at, main { c.positionMs })
            report("reopened_movie", JSONObject().put("savedMs", at).put("restoredMs", main { c.positionMs })
                .put("restoredMuted", true).put("restoredSwap", true).put("restoredPreviewPair", true))
        } finally { close(c) }
    }

    @Test fun failedAndTemporaryOpensPreserveTheCurrentFrameAndPriorBookmark() = withDocuments { d ->
        var c = controller(d)
        try {
            main { c.enterPlayback() }
            open(c, d.movie, true)
            await("durable silent movie") { c.isVideo && !c.hasAudio && c.recent?.uri == d.movie.toString() }
            val at = main { minOf(1000L, c.durationMs / 2) }
            val beforeSeek = main {
                val previous = c.frame
                if (c.playing) c.togglePlay()
                c.seek(at)
                previous
            }
            await("source parked on requested frame") { !c.playing && c.positionMs == at && c.frame != null && c.frame !== beforeSeek }
            val stable = main { eyes(checkNotNull(c.frame)) }
            main { c.openExternal(d.broken, persistableOffered = true) }
            assertTrue("provider did not receive failing open", d.faultEntered.await(5, TimeUnit.SECONDS))
            try {
                main {
                    assertEquals(d.movie.lastPathSegment, c.title)
                    assertNotNull("current movie vanished while testing the next document", c.frame)
                    assertArrayEquals(stable.left, eyes(checkNotNull(c.frame)).left)
                    assertEquals(d.movie.toString(), c.recent?.uri)
                }
            } finally { d.finishFault.countDown() }
            await("recoverable open error") { !c.loading && c.error != null }
            main {
                assertTrue(c.isVideo && !c.playing)
                assertEquals(at, c.positionMs)
                assertEquals(d.movie.lastPathSegment, c.title)
                assertArrayEquals(stable.right, eyes(checkNotNull(c.frame)).right)
            }
            open(c, d.photo, false)
            main {
                assertFalse(c.isVideo)
                assertEquals(d.movie.toString(), c.recent?.uri)
            }
            assertFalse("one-time share retained a read grant", d.hasGrant(d.photo))
            close(c)
            c = controller(d)
            assertEquals(d.movie.toString(), main { c.recent?.uri })
            main { c.enterPlayback(); c.resumeRecent() }
            await("original movie after temporary share") { c.title == d.movie.lastPathSegment && c.positionMs == at && !c.playing && c.frame != null }
            report("staged_failure_and_temporary_share", JSONObject().put("unchangedFrame", true)
                .put("bookmarkPositionMs", at).put("temporaryPhotoGranted", false))
        } finally { d.finishFault.countDown(); close(c) }
    }

    private data class Eyes(val width: Int, val height: Int, val left: IntArray, val right: IntArray)
    private fun eyes(bitmap: Bitmap): Eyes {
        require(bitmap.width % 2 == 0)
        val width = bitmap.width / 2
        val left = IntArray(width * bitmap.height)
        val right = IntArray(left.size)
        bitmap.getPixels(left, 0, width, 0, 0, width, bitmap.height)
        bitmap.getPixels(right, 0, width, width, 0, width, bitmap.height)
        return Eyes(width, bitmap.height, left, right)
    }

    private fun nextEyes(c: LegacyViewerFacade, label: String, condition: () -> Boolean = { true }, action: () -> Unit): Eyes {
        val previous = main { c.frame.also { action() } }
        await(label) { !c.loading && c.frame != null && c.frame !== previous && condition() }
        return main { eyes(checkNotNull(c.frame)) }
    }

    private fun markerX(pixels: IntArray, width: Int, color: Int): Double {
        var count = 0
        var sum = 0L
        for (i in pixels.indices) if (pixels[i] == color) {
            sum += i % width
            count++
        }
        assertTrue("fixture color marker absent", count > 180)
        return sum.toDouble() / count
    }

    @Test fun mapMovesNearMarkerSwapExchangesWholeEyesAndZeroStrengthRestoresTheOriginal() = withDocuments { d ->
        var c = controller(d)
        try {
            main { c.enterPlayback() }
            open(c, d.photo, true)
            nextEyes(c,"strong comfort setting") { c.setDepthStrength(1f) }
            nextEyes(c,"map-derived pair", { c.hasMap && c.depthMode == DepthMode.MAP }) {
                c.openMap(d.depth,persistableOffered = true)
            }
            val stereo = nextEyes(c, "map with the far marker on the screen plane",
                { c.controller.state.value.convergence == 0f }) { c.controller.setConvergence(0f) }
            assertEquals(Documents.WIDTH, stereo.width)
            assertEquals(Documents.HEIGHT, stereo.height)
            val near = markerX(stereo.left, stereo.width, Color.RED) - markerX(stereo.right, stereo.width, Color.RED)
            val far = markerX(stereo.left, stereo.width, Color.CYAN) - markerX(stereo.right, stereo.width, Color.CYAN)
            assertTrue("near red marker did not move in opposite directions", near > 3.0)
            assertTrue("far cyan reference moved", abs(far) < .2)
            val swapped = nextEyes(c,"exchanged stereo views") { c.swapEyes() }
            assertArrayEquals(stereo.left, swapped.right)
            assertArrayEquals(stereo.right, swapped.left)
            val flat = nextEyes(c,"zero horizontal disparity") { c.setDepthStrength(0f) }
            val source = openMedia(d.context, d.photo).use { media ->
                val image = media.frame(0L)
                try { IntArray(image.width * image.height).also { image.getPixels(it, 0, image.width, 0, 0, image.width, image.height) } }
                finally { image.recycle() }
            }
            assertArrayEquals(source, flat.left)
            assertArrayEquals(source, flat.right)
            close(c)
            c = controller(d)
            main { c.enterPlayback(); c.resumeRecent() }
            await("remembered image and its depth map") {
                c.title == d.photo.lastPathSegment && c.hasMap && c.depthMode == DepthMode.MAP &&
                    c.swapped && c.strength == 0f && c.frame != null
            }
            assertTrue(d.hasGrant(d.photo) && d.hasGrant(d.depth))
            main { c.forgetRecent(); c.setDepthStrength(.6f); c.swapEyes() }
            close(c)
            c = controller(d)
            assertNull("changing a forgotten item recreated its bookmark", main { c.recent })
            assertFalse(d.hasGrant(d.photo))
            assertFalse(d.hasGrant(d.depth))
            report("map_swap_flat_and_forget", JSONObject().put("redDisparityPx", near)
                .put("cyanDisparityPx", far).put("comparedPixelsPerEye", source.size)
                .put("originalBothEyesAtZero", true).put("fixtureGrantsReleased", true))
        } finally { close(c) }
    }
}
