package io.github.boulea7.openstereo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ResumeEntryCodec] / [OpenResumeEntry] 的归一化与往返测试（WP3，≥7 例）。
 * 坏值不抛异常、安全回落是核心契约。
 */
class ResumeEntryCodecTest {

    private fun fullEntry() = OpenResumeEntry(
        uri = "content://com.example/media/movie.mp4",
        title = "movie.mp4",
        isVideo = true,
        durationMs = 12_000L,
        positionMs = 3_400L,
        strength = 0.72f,
        swapped = true,
        previewPair = true,
        muted = true,
        depthMode = DepthModeKeys.MODEL,
        mapUri = null,
        strengthPreset = "STRONG",
        highContrast = true,
        reduceMotion = true,
        guideDismissed = true,
    )

    @Test
    fun encodeUsesSnakeCaseKeysAndRoundTripsAllFields() {
        val encoded = fullEntry().encode()

        // 蛇形键全集。
        listOf(
            "uri", "title", "is_video", "duration_ms", "position_ms", "strength",
            "swapped", "preview_pair", "muted", "depth_mode", "map_uri",
            "strength_preset", "high_contrast", "reduce_motion", "guide_dismissed",
        ).forEach { key -> assertTrue("missing snake key $key", encoded.containsKey(key)) }

        val decoded = ResumeEntryCodec.decode(encoded)
        requireNotNull(decoded)
        assertEquals(fullEntry(), decoded)
    }

    @Test
    fun encodeDecodeRoundTripsPhotoWithMap() {
        val entry = OpenResumeEntry(
            uri = "content://provider/photo.png",
            title = "photo.png",
            isVideo = false,
            durationMs = 0L,
            positionMs = 9_999L, // 非视频位置必须被归一化为 0
            strength = 0.45f,
            depthMode = DepthModeKeys.MAP,
            mapUri = "content://provider/depth.png",
        )
        val decoded = ResumeEntryCodec.decode(entry.encode())
        requireNotNull(decoded)
        assertEquals("content://provider/photo.png", decoded.uri)
        assertFalse(decoded.isVideo)
        assertEquals(0L, decoded.positionMs)
        assertEquals(DepthModeKeys.MAP, decoded.depthMode)
        assertEquals("content://provider/depth.png", decoded.mapUri)
    }

    @Test
    fun invalidStrengthFallsBackToDefaultThenClamps() {
        val base = mapOf(ResumeEntryCodec.KEY_URI to "content://x/a")

        // 不可解析 / 非有限 → 默认 0.45。
        assertEquals(OpenResumeEntry.DEFAULT_STRENGTH,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_STRENGTH to "abc"))!!.strength, 1e-6f)
        assertEquals(OpenResumeEntry.DEFAULT_STRENGTH,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_STRENGTH to "NaN"))!!.strength, 1e-6f)
        assertEquals(OpenResumeEntry.DEFAULT_STRENGTH,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_STRENGTH to "Infinity"))!!.strength, 1e-6f)

        // 可解析但越界 → clamp。
        assertEquals(1f,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_STRENGTH to "2.0"))!!.strength, 1e-6f)
        assertEquals(0f,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_STRENGTH to "-0.5"))!!.strength, 1e-6f)
        assertEquals(0.8f,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_STRENGTH to "0.8"))!!.strength, 1e-6f)
    }

    @Test
    fun invalidDepthModeAndMapWithoutUriFallBackToQuick() {
        val base = mapOf(ResumeEntryCodec.KEY_URI to "content://x/a")

        assertEquals(DepthModeKeys.QUICK,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_DEPTH_MODE to "WEIRD"))!!.depthMode)
        assertEquals(DepthModeKeys.QUICK,
            ResumeEntryCodec.decode(base + (ResumeEntryCodec.KEY_DEPTH_MODE to "model"))!!.depthMode)

        // MAP 但 mapUri 缺失/空白 → QUICK。
        val mapNoUri = base + mapOf(
            ResumeEntryCodec.KEY_DEPTH_MODE to DepthModeKeys.MAP,
            ResumeEntryCodec.KEY_MAP_URI to "",
        )
        val decoded = ResumeEntryCodec.decode(mapNoUri)
        assertEquals(DepthModeKeys.QUICK, decoded!!.depthMode)
        assertNull(decoded.mapUri)

        // MAP 且有 mapUri → 保留。
        val mapWithUri = base + mapOf(
            ResumeEntryCodec.KEY_DEPTH_MODE to DepthModeKeys.MAP,
            ResumeEntryCodec.KEY_MAP_URI to "content://x/depth",
        )
        assertEquals(DepthModeKeys.MAP, ResumeEntryCodec.decode(mapWithUri)!!.depthMode)
    }

    @Test
    fun negativeTimesBecomeZeroAndPositionIsTruncatedToDuration() {
        val map = mapOf(
            ResumeEntryCodec.KEY_URI to "content://x/m",
            ResumeEntryCodec.KEY_IS_VIDEO to "true",
            ResumeEntryCodec.KEY_DURATION_MS to "-500",
            ResumeEntryCodec.KEY_POSITION_MS to "-900",
        )
        val decoded = ResumeEntryCodec.decode(map)!!
        assertEquals(0L, decoded.durationMs)
        assertEquals(0L, decoded.positionMs)

        val truncated = ResumeEntryCodec.decode(
            mapOf(
                ResumeEntryCodec.KEY_URI to "content://x/m",
                ResumeEntryCodec.KEY_IS_VIDEO to "true",
                ResumeEntryCodec.KEY_DURATION_MS to "1000",
                ResumeEntryCodec.KEY_POSITION_MS to "5000",
            ),
        )!!
        assertEquals(1_000L, truncated.durationMs)
        assertEquals(1_000L, truncated.positionMs)
    }

    @Test
    fun nonVideoPositionIsAlwaysZeroEvenWhenDurationPresent() {
        val decoded = ResumeEntryCodec.decode(
            mapOf(
                ResumeEntryCodec.KEY_URI to "content://x/p",
                ResumeEntryCodec.KEY_IS_VIDEO to "false",
                ResumeEntryCodec.KEY_DURATION_MS to "8000",
                ResumeEntryCodec.KEY_POSITION_MS to "7000",
            ),
        )!!
        assertFalse(decoded.isVideo)
        assertEquals(0L, decoded.positionMs)
        // 图片时长保留归一化值（控制器实际写 0）。
        assertEquals(8_000L, decoded.durationMs)
    }

    @Test
    fun booleansAcceptOnlyLiteralTrue() {
        val map = mapOf(ResumeEntryCodec.KEY_URI to "content://x/a")
        listOf(
            "true" to true,
            "True" to false,
            "TRUE" to false,
            "false" to false,
            "1" to false,
            "" to false,
            "yes" to false,
        ).forEach { (value, expected) ->
            val decoded = ResumeEntryCodec.decode(map + (ResumeEntryCodec.KEY_SWAPPED to value))!!
            assertEquals("swapped=$value", expected, decoded.swapped)
        }
        val allFlags = ResumeEntryCodec.decode(
            map + mapOf(
                ResumeEntryCodec.KEY_PREVIEW_PAIR to "true",
                ResumeEntryCodec.KEY_MUTED to "true",
                ResumeEntryCodec.KEY_HIGH_CONTRAST to "true",
                ResumeEntryCodec.KEY_REDUCE_MOTION to "true",
                ResumeEntryCodec.KEY_GUIDE_DISMISSED to "true",
            ),
        )!!
        assertTrue(allFlags.previewPair)
        assertTrue(allFlags.muted)
        assertTrue(allFlags.highContrast)
        assertTrue(allFlags.reduceMotion)
        assertTrue(allFlags.guideDismissed)
    }

    @Test
    fun badValuesNeverThrowAndMissingUriReturnsNull() {
        // 空 map / null / 缺 uri → null。
        assertNull(ResumeEntryCodec.decode(emptyMap()))
        assertNull(ResumeEntryCodec.decode(null))
        assertNull(ResumeEntryCodec.decode(mapOf(ResumeEntryCodec.KEY_TITLE to "no uri")))
        assertNull(ResumeEntryCodec.decode(mapOf(ResumeEntryCodec.KEY_URI to "   ")))

        // 满是垃圾值的 map 也不抛，回落默认。
        val garbage = mapOf(
            ResumeEntryCodec.KEY_URI to "content://x/garbage",
            ResumeEntryCodec.KEY_TITLE to "??",
            ResumeEntryCodec.KEY_IS_VIDEO to "maybe",
            ResumeEntryCodec.KEY_DURATION_MS to "not-a-number",
            ResumeEntryCodec.KEY_POSITION_MS to "NaN",
            ResumeEntryCodec.KEY_STRENGTH to "??",
            ResumeEntryCodec.KEY_DEPTH_MODE to "NOPE",
            ResumeEntryCodec.KEY_SWAPPED to "yes",
        )
        val decoded = ResumeEntryCodec.decode(garbage)
        requireNotNull(decoded)
        assertEquals("content://x/garbage", decoded.uri)
        assertFalse(decoded.isVideo)
        assertEquals(0L, decoded.durationMs)
        assertEquals(0L, decoded.positionMs)
        assertEquals(OpenResumeEntry.DEFAULT_STRENGTH, decoded.strength, 1e-6f)
        assertEquals(DepthModeKeys.QUICK, decoded.depthMode)
        assertFalse(decoded.swapped)
    }

    @Test
    fun minimalUriMapAppliesAllDefaults() {
        val decoded = ResumeEntryCodec.decode(mapOf(ResumeEntryCodec.KEY_URI to "android.resource://io.github.boulea7.openstereo/raw/sample_photo"))!!
        assertEquals("", decoded.title)
        assertFalse(decoded.isVideo)
        assertEquals(0L, decoded.durationMs)
        assertEquals(0L, decoded.positionMs)
        assertEquals(0.45f, decoded.strength, 1e-6f)
        assertFalse(decoded.swapped)
        assertFalse(decoded.previewPair)
        assertFalse(decoded.muted)
        assertEquals(DepthModeKeys.QUICK, decoded.depthMode)
        assertNull(decoded.mapUri)
        assertNull(decoded.strengthPreset)
        assertFalse(decoded.highContrast)
        assertFalse(decoded.reduceMotion)
        assertFalse(decoded.guideDismissed)
    }
}
