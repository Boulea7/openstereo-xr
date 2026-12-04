package io.github.boulea7.openstereo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP7 [OpenSettingsStore] 纯 JVM 测试（任务书 OpenSettingsStoreTest）：
 * - [OpenResumeEntry] 全字段经 [ResumeEntryCodec] 编码往返；
 * - 坏值 / 缺 uri 宽容归一化，decode 不抛异常；
 * - 节流写入期间只保留最后态，flush / 到期后落盘最后一个条目。
 *
 * 存储接缝用 [InMemorySettingsKeyValueStore]，时钟手动推进，确定性无 Android。
 */
class OpenSettingsStoreTest {

    private fun fullEntry(
        strength: Float = 0.8f,
        depthMode: String = DepthModeKeys.MAP,
        mapUri: String? = "content://com.android.providers.media.documents/document/image%3A9",
    ) = OpenResumeEntry(
        uri = "content://com.android.providers.media.documents/document/video%3A1024",
        title = "山间旅行.mp4",
        isVideo = true,
        durationMs = 240_000L,
        positionMs = 42_000L,
        strength = strength,
        swapped = true,
        previewPair = true,
        muted = true,
        depthMode = depthMode,
        mapUri = mapUri,
        strengthPreset = "STRONG",
        highContrast = true,
        reduceMotion = true,
        guideDismissed = true,
    )

    @Test
    fun fullEntryEncodesAndDecodesRoundTrip() {
        val kv = InMemorySettingsKeyValueStore()
        val store = OpenSettingsStore(kv, nowMillis = { 1_000L })

        store.save(fullEntry())
        val loaded = store.load()

        assertNotNull(loaded)
        val entry = loaded!!
        assertEquals("content://com.android.providers.media.documents/document/video%3A1024", entry.uri)
        assertEquals("山间旅行.mp4", entry.title)
        assertTrue(entry.isVideo)
        assertEquals(240_000L, entry.durationMs)
        assertEquals(42_000L, entry.positionMs)
        assertEquals(0.8f, entry.strength, 1e-6f)
        assertTrue(entry.swapped)
        assertTrue(entry.previewPair)
        assertTrue(entry.muted)
        assertEquals(DepthModeKeys.MAP, entry.depthMode)
        assertEquals("content://com.android.providers.media.documents/document/image%3A9", entry.mapUri)
        assertEquals("STRONG", entry.strengthPreset)
        assertTrue(entry.highContrast)
        assertTrue(entry.reduceMotion)
        assertTrue(entry.guideDismissed)

        // 落盘键全部带 entry_ 前缀且覆盖 codec 全字段。
        val rawKeys = kv.allStrings().keys
        ResumeEntryCodec.encode(fullEntry()).keys.forEach { codecKey ->
            assertTrue("missing prefixed key entry_$codecKey", rawKeys.contains("entry_$codecKey"))
        }
    }

    @Test
    fun badValuesFallBackToSafeDefaultsWithoutThrowing() {
        val kv = InMemorySettingsKeyValueStore()
        // 直接写入一批坏值（模拟旧版本 / 损坏 SharedPreferences）。
        kv.putString("entry_uri", "content://broken/doc")
        kv.putString("entry_title", "")
        kv.putString("entry_is_video", "maybe")
        kv.putString("entry_duration_ms", "not-a-number")
        kv.putString("entry_position_ms", "-999")
        kv.putString("entry_strength", "oops")
        kv.putString("entry_swapped", "yes")
        kv.putString("entry_preview_pair", "1")
        kv.putString("entry_muted", "true ")
        kv.putString("entry_depth_mode", "HOLOGRAM")
        kv.putString("entry_map_uri", "")
        kv.putString("entry_strength_preset", "")
        kv.putString("entry_high_contrast", "true")
        kv.putString("entry_reduce_motion", "false")
        kv.putString("entry_guide_dismissed", "true")

        val entry = OpenSettingsStore(kv).load()
        assertNotNull(entry)
        entry!!
        assertEquals(OpenResumeEntry.DEFAULT_STRENGTH, entry.strength, 0f)
        assertEquals(DepthModeKeys.QUICK, entry.depthMode)
        assertNull(entry.mapUri)
        assertFalse(entry.isVideo)
        assertEquals(0L, entry.durationMs)
        assertEquals(0L, entry.positionMs)
        assertFalse(entry.swapped)
        assertFalse(entry.previewPair)
        // 布尔只认严格字符串 "true"。
        assertFalse(entry.muted)
        assertTrue(entry.highContrast)
        assertFalse(entry.reduceMotion)
        assertTrue(entry.guideDismissed)
    }

    @Test
    fun missingUriReturnsNull() {
        val store = OpenSettingsStore(InMemorySettingsKeyValueStore())
        assertNull(store.load())

        val kv = InMemorySettingsKeyValueStore()
        kv.putString("entry_strength", "0.5")
        assertNull(OpenSettingsStore(kv).load())
    }

    @Test
    fun throttledSavesKeepOnlyLastStateUntilFlush() {
        val kv = InMemorySettingsKeyValueStore()
        var now = 0L
        val store = OpenSettingsStore(kv, nowMillis = { now }, throttleMs = 5_000L)

        // 首次保存：无上次落盘时间，立即写入 A。
        store.saveThrottled(fullEntry(strength = 0.1f, depthMode = DepthModeKeys.QUICK, mapUri = null))
        assertEquals(0.1f, store.load()!!.strength, 1e-6f)

        // 节流窗口内连续 B / C：只更新 pending，存储仍是 A。
        now = 100L
        store.saveThrottled(fullEntry(strength = 0.2f, depthMode = DepthModeKeys.QUICK, mapUri = null))
        assertEquals(0.1f, store.load()!!.strength, 1e-6f)

        now = 200L
        store.saveThrottled(fullEntry(strength = 0.3f, depthMode = DepthModeKeys.QUICK, mapUri = null))
        assertEquals(0.1f, store.load()!!.strength, 1e-6f)

        // 显式 flush：最后态 C 落盘。
        store.flushPending(now)
        assertEquals(0.3f, store.load()!!.strength, 1e-6f)

        // 超过节流窗口的下一次保存立即落盘 D。
        now = 6_000L
        store.saveThrottled(fullEntry(strength = 0.9f, depthMode = DepthModeKeys.QUICK, mapUri = null))
        assertEquals(0.9f, store.load()!!.strength, 1e-6f)
    }

    @Test
    fun immediateSaveReplacesPendingThrottledState() {
        val kv = InMemorySettingsKeyValueStore()
        var now = 0L
        val store = OpenSettingsStore(kv, nowMillis = { now }, throttleMs = 5_000L)

        store.saveThrottled(fullEntry(strength = 0.2f, depthMode = DepthModeKeys.QUICK, mapUri = null))
        // 关键动作立即保存 E，并清掉 pending。
        store.save(fullEntry(strength = 0.6f, depthMode = DepthModeKeys.QUICK, mapUri = null))
        assertEquals(0.6f, store.load()!!.strength, 1e-6f)

        // flush 不应把旧 pending 再写回。
        now = 100L
        store.flushPending(now)
        assertEquals(0.6f, store.load()!!.strength, 1e-6f)
    }
}
