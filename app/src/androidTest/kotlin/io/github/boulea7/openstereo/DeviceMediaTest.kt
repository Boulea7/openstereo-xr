package io.github.boulea7.openstereo

import io.github.boulea7.openstereo.depth.MonocularDepth
import io.github.boulea7.openstereo.media.openMedia
import io.github.boulea7.openstereo.stereo.StereoConverter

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
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Uses only the bundled media. No Activity, file picker, screen capture or runtime permission. */
@RunWith(AndroidJUnit4::class)
class DeviceMediaTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun sample(name: String) = Uri.parse("android.resource://${context.packageName}/raw/$name")

    private fun emit(metrics: JSONObject) {
        instrumentation.sendStatus(2, Bundle().apply { putString("stereo_metrics", metrics.toString()) })
    }

    private fun pixels(bitmap: Bitmap) = IntArray(bitmap.width * bitmap.height).also {
        bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }

    private fun eyeDifferenceCount(pair: IntArray, width: Int, height: Int): Int {
        assertEquals(width * height * 2, pair.size)
        var different = 0
        for (y in 0 until height) {
            val start = y * width * 2
            for (x in 0 until width) if (pair[start + x] != pair[start + width + x]) different++
        }
        return different
    }

    @Test fun photoProducesTwoDistinctEyeViews() {
        assertEquals(Application::class.java, context.applicationContext.javaClass)
        openMedia(context, sample("sample_photo"), videoHint = false).use { input ->
            assertFalse(input.video)
            val bitmap = input.frame(0L)
            try {
                assertEquals(Bitmap.Config.ARGB_8888, bitmap.config)
                val source = pixels(bitmap)
                val flat = StereoConverter.convert(source, bitmap.width, bitmap.height, 0f, false)
                assertEquals(0, eyeDifferenceCount(flat, bitmap.width, bitmap.height))
                val t = SystemClock.elapsedRealtimeNanos()
                val stereo = StereoConverter.convert(source, bitmap.width, bitmap.height, 0.8f, false)
                val synthesisMs = (SystemClock.elapsedRealtimeNanos() - t) / 1_000_000.0
                val different = eyeDifferenceCount(stereo, bitmap.width, bitmap.height)
                emit(JSONObject().put("sample", "bundled_photo").put("width", bitmap.width).put("height", bitmap.height)
                    .put("eyeDifferencePixels", different).put("synthesisMs", synthesisMs))
                assertTrue("Nonzero depth did not separate the two eyes", different > source.size / 100)
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test fun videoSeeksAndConvertsChangingFrames() {
        openMedia(context, sample("sample_motion"), videoHint = true).use { input ->
            assertTrue(input.video)
            assertTrue(input.durationMs >= 1000)
            val hashes = mutableListOf<Int>()
            val readings = JSONArray()
            val times = listOf(0L, input.durationMs / 5, input.durationMs / 2, input.durationMs * 3 / 4, 0L)
            for (time in times) {
                val t = SystemClock.elapsedRealtimeNanos()
                val bitmap = input.frame(time, 384)
                try {
                    val decoded = SystemClock.elapsedRealtimeNanos()
                    val source = pixels(bitmap)
                    hashes.add(source.contentHashCode())
                    val stereo = StereoConverter.convert(source, bitmap.width, bitmap.height, 0.75f, false)
                    val converted = SystemClock.elapsedRealtimeNanos()
                    val different = eyeDifferenceCount(stereo, bitmap.width, bitmap.height)
                    readings.put(JSONObject().put("requestedMs", time).put("width", bitmap.width)
                        .put("height", bitmap.height).put("eyeDifferencePixels", different)
                        .put("decodeMs", (decoded - t) / 1_000_000.0)
                        .put("pixelsAndSynthesisMs", (converted - decoded) / 1_000_000.0))
                    assertTrue("Video frame produced identical eyes", different > 0)
                } finally {
                    bitmap.recycle()
                }
            }
            val unique = hashes.toSet().size
            emit(JSONObject().put("sample", "bundled_video").put("durationMs", input.durationMs)
                .put("uniqueDecodedFrames", unique).put("seekBackMatched", hashes.first() == hashes.last())
                .put("samples", readings))
            assertTrue("Decoder returned the same image at different timestamps", unique >= 3)
            assertEquals("Seeking back to zero should decode the original frame", hashes.first(), hashes.last())
        }
    }

    @Test fun pickedDocumentHonoursExifAndReturnsIndependentFrames() {
        val file = File.createTempFile("rotation-", ".jpg", context.cacheDir)
        try {
            val original = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
            val pattern = IntArray(80 * 40) { if (it % 80 < 40) Color.RED else Color.BLUE }
            original.setPixels(pattern, 0, 80, 0, 0, 80, 40)
            try {
                file.outputStream().use { assertTrue(original.compress(Bitmap.CompressFormat.JPEG, 97, it)) }
            } finally {
                original.recycle()
            }
            ExifInterface(file.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val testAuthority = "io.github.boulea7.openstereo.test.document"
            val provider = object : ContentProvider() {
                override fun onCreate() = true
                override fun getType(uri: Uri) = "image/jpeg"
                override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                    check(uri.path == "/rotation" && mode == "r")
                    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }
                override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                                   selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("Read only")
                override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Read only")
                override fun update(uri: Uri, values: ContentValues?, selection: String?,
                                    selectionArgs: Array<out String>?): Int = error("Read only")
            }
            provider.attachInfo(context, ProviderInfo().apply { authority = testAuthority })
            val resolver = ContentResolver.wrap(provider)
            val local = object : ContextWrapper(context) {
                override fun getContentResolver(): ContentResolver = resolver
                override fun getApplicationContext(): Context = this
            }
            openMedia(local, Uri.parse("content://$testAuthority/rotation")).use { input ->
                assertEquals(40, input.width)
                assertEquals(80, input.height)
                input.frame(0).recycle()
                val next = input.frame(0, 40)
                try {
                    assertEquals(20, next.width)
                    assertEquals(40, next.height)
                    val top = next.getPixel(10, 6)
                    val bottom = next.getPixel(10, 32)
                    assertTrue(Color.red(top) > Color.blue(top) && Color.blue(bottom) > Color.red(bottom))
                    emit(JSONObject().put("sample", "private_generated_document").put("rotation", 90)
                        .put("width", next.width).put("height", next.height))
                } finally {
                    next.recycle()
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test fun localModelGeneratesVaryingDepthAndTwoViews() {
        openMedia(context, sample("sample_photo"), videoHint = false).use { input ->
            val bitmap = input.frame(0L, 384)
            try {
                MonocularDepth(context).use { model ->
                    val t = SystemClock.elapsedRealtimeNanos()
                    val depth = model.estimate(bitmap)
                    val elapsedMs = (SystemClock.elapsedRealtimeNanos() - t) / 1_000_000.0
                    assertEquals(bitmap.width * bitmap.height, depth.size)
                    assertTrue("Depth map contains invalid values", depth.all { it.isFinite() })
                    val low = depth.minOrNull()!!
                    val high = depth.maxOrNull()!!
                    val stereo = StereoConverter.convert(pixels(bitmap), bitmap.width, bitmap.height, 0.8f, false, depth)
                    val changed = eyeDifferenceCount(stereo, bitmap.width, bitmap.height)
                    emit(JSONObject().put("sample", "bundled_photo_model").put("backend", model.backend)
                        .put("estimateMs", elapsedMs).put("width", bitmap.width).put("height", bitmap.height)
                        .put("minRelativeDepth", low.toDouble()).put("maxRelativeDepth", high.toDouble())
                        .put("eyeDifferencePixels", changed))
                    assertTrue("Model returned a constant depth map", high - low > .01f)
                    assertTrue("Model depth produced identical eyes", changed > 0)
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
