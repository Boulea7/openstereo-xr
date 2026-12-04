package io.github.boulea7.openstereo.depth

import io.github.boulea7.openstereo.app.DepthMode as AppDepthMode
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.support.FakeDepthEngine
import io.github.boulea7.openstereo.app.ports.DepthEnginePort
import io.github.boulea7.openstereo.app.ports.DepthResult
import io.github.boulea7.openstereo.app.ports.FramePixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * WP7 深度路由 / 门禁纯 JVM 测试（任务书 DepthProviderFallbackTest）：
 * - [DepthMapPolicy.aspectOk] 的 ±2% 边界（0.98 / 1.02 通过，0.97 / 1.03 拒绝）；
 * - [DepthEngineRouter] 按模式选择，MODEL / MAP 提供者受控失败或门禁缺失时
 *   回退 [QuickDepthProvider] 并回传 model_unavailable / map_aspect；
 * - [QuickDepthProvider] 确定性、归一化、尺寸正确；
 * - [MapDepthProvider] 宽高比不符抛 [DepthMapRejectedException]，匹配时亮度采样；
 * - [ModelDepthProvider] 120ms 节流复用、reset 后重推理、失败受控抛出。
 */
class DepthProviderFallbackTest {

    private fun frame(w: Int = 8, h: Int = 4, seed: Int = 7): FramePixels =
        FramePixels(w, h, IntArray(w * h) { index ->
            0xFF000000.toInt() or ((index * seed) and 0xFF) or (((index * 13) and 0xFF) shl 8)
        })

    // ---------------- DepthMapPolicy.aspectOk ----------------

    @Test
    fun aspectOkAcceptsExactlyTwoPercentBoundaries() {
        // 照片 1:1；深度图宽高比 0.98 / 1.02 恰在 ±2% 边界（含）。
        assertTrue(DepthMapPolicy.aspectOk(100, 100, 98, 100))
        assertTrue(DepthMapPolicy.aspectOk(100, 100, 102, 100))
        // 超出边界拒绝。
        assertFalse(DepthMapPolicy.aspectOk(100, 100, 97, 100))
        assertFalse(DepthMapPolicy.aspectOk(100, 100, 103, 100))
    }

    @Test
    fun aspectOkHandlesRealFrameSizesAndInvalidDimensions() {
        // 单眼 384x216（16:9）与同比例深度图。
        assertTrue(DepthMapPolicy.aspectOk(384, 216, 384, 216))
        // 768x216 整幅 SBS 口径与 384x216 单眼同比例（WP8 布局契约同源）。
        assertTrue(DepthMapPolicy.aspectOk(384, 216, 768, 432))
        assertFalse(DepthMapPolicy.aspectOk(0, 100, 100, 100))
        assertFalse(DepthMapPolicy.aspectOk(100, 0, 100, 100))
        assertFalse(DepthMapPolicy.aspectOk(100, 100, 0, 100))
        assertFalse(DepthMapPolicy.aspectOk(100, 100, 100, 0))
    }

    // ---------------- QuickDepthProvider ----------------

    @Test
    fun quickProviderProducesDeterministicNormalizedDepth() {
        val pixels = IntArray(32 * 24) { index ->
            0xFF000000.toInt() or ((index * 31) and 0xFF)
        }
        val f = FramePixels(32, 24, pixels)
        val provider = QuickDepthProvider()

        val first = provider.inverseDepth(f)
        val second = provider.inverseDepth(f)

        assertEquals(32 * 24, first.size)
        assertTrue(first.contentEquals(second))
        assertTrue(first.all { it.isFinite() && it in 0f..1f })

        val result = provider.depthFor(f, AppDepthMode.QUICK, null)
        assertEquals(QuickDepthProvider.BACKEND_LABEL, result.backend)
        assertNotNull(result.depth)
        assertEquals(32 * 24, result.depth!!.size)
        assertTrue(result.depth.all { it in 0..255 })
    }

    // ---------------- DepthEngineRouter fallback ----------------

    @Test
    fun routerSelectsQuickForQuickMode() {
        val router = DepthEngineRouter(quick = QuickDepthProvider())
        val result = router.depthFor(frame(), AppDepthMode.QUICK, null)
        assertEquals(QuickDepthProvider.BACKEND_LABEL, result.backend)
        assertEquals(QuickDepthProvider.BACKEND_LABEL, router.backendName)
        assertNull(router.lastFallbackKey)
    }

    @Test
    fun modelFailureFallsBackToQuickAndReportsModelUnavailable() {
        val fallbackKeys = mutableListOf<String>()
        val failingModel = FakeDepthEngine(backend = "midas-gpu", fail = true)
        val router = DepthEngineRouter(
            quick = QuickDepthProvider(),
            model = failingModel,
            onFallback = { fallbackKeys.add(it) },
        )

        val result = router.depthFor(frame(), AppDepthMode.MODEL, null)

        assertEquals(QuickDepthProvider.BACKEND_LABEL, result.backend)
        assertEquals(1, failingModel.calls.size)
        assertEquals(listOf(OpenStereoController.ERR_MODEL_UNAVAILABLE), fallbackKeys)
        assertEquals(OpenStereoController.ERR_MODEL_UNAVAILABLE, router.lastFallbackKey)
    }

    @Test
    fun mapFailureFallsBackToQuickAndReportsMapAspect() {
        val fallbackKeys = mutableListOf<String>()
        val failingMap = FakeDepthEngine(backend = "depth-map", fail = true)
        val router = DepthEngineRouter(
            quick = QuickDepthProvider(),
            map = failingMap,
            onFallback = { fallbackKeys.add(it) },
        )

        val result = router.depthFor(frame(), AppDepthMode.MAP, "content://depth/map")

        assertEquals(QuickDepthProvider.BACKEND_LABEL, result.backend)
        assertEquals(1, failingMap.calls.size)
        assertEquals(listOf(OpenStereoController.ERR_MAP_ASPECT), fallbackKeys)
        assertEquals(OpenStereoController.ERR_MAP_ASPECT, router.lastFallbackKey)
    }

    @Test
    fun missingModelGateRoutesToQuickWithModelUnavailable() {
        val fallbackKeys = mutableListOf<String>()
        val router = DepthEngineRouter(
            quick = QuickDepthProvider(),
            model = null,
            onFallback = { fallbackKeys.add(it) },
        )

        val result = router.depthFor(frame(), AppDepthMode.MODEL, null)

        assertEquals(QuickDepthProvider.BACKEND_LABEL, result.backend)
        assertEquals(listOf(OpenStereoController.ERR_MODEL_UNAVAILABLE), fallbackKeys)
    }

    @Test
    fun routerCloseClosesAllProviders() {
        val quick = RecordingPort()
        val model = RecordingPort()
        val map = RecordingPort()
        val router = DepthEngineRouter(quick = quick, model = model, map = map)
        router.close()
        assertTrue(quick.closed)
        assertTrue(model.closed)
        assertTrue(map.closed)
    }

    private class RecordingPort : DepthEnginePort {
        var closed = false
        override val backendName: String = "recording"
        override fun depthFor(frame: FramePixels, mode: AppDepthMode, mapUri: String?): DepthResult =
            DepthResult(IntArray(frame.width * frame.height), backendName, 0L)
        override fun close() {
            closed = true
        }
    }

    // ---------------- MapDepthProvider ----------------

    @Test
    fun mapProviderRejectsAspectMismatch() {
        // 深度图 1:1，照片帧 2:1 → 偏差 100%，必须抛 map_aspect 受控异常。
        val loader = MapImageLoader { MapImage(100, 100, IntArray(10_000) { 0xFF808080.toInt() }) }
        val provider = MapDepthProvider(loader)
        val photo = frame(w = 200, h = 100)

        try {
            provider.depthFor(photo, AppDepthMode.MAP, "content://map/square")
            fail("expected DepthMapRejectedException")
        } catch (expected: DepthMapRejectedException) {
            // 路由层会把它翻译成 ERR_MAP_ASPECT。
        }
    }

    @Test
    fun mapProviderAcceptsMatchingAspectAndSamplesLuminance() {
        // 4x2 灰度图（亮度 200）与 8x4 帧同比例；最近邻采样后每像素亮度 200。
        val gray = 0xFFC8C8C8.toInt()
        val loader = MapImageLoader { MapImage(4, 2, IntArray(8) { gray }) }
        val provider = MapDepthProvider(loader)

        val result = provider.depthFor(frame(w = 8, h = 4), AppDepthMode.MAP, "content://map/ok")

        assertNotNull(result.depth)
        assertEquals(32, result.depth!!.size)
        assertTrue(result.depth.all { it == 200 })
        assertEquals(MapDepthProvider.BACKEND_LABEL, result.backend)

        // 同 URI 第二次走缓存。
        val second = provider.depthFor(frame(w = 8, h = 4), AppDepthMode.MAP, "content://map/ok")
        assertEquals(result.depth, second.depth)
    }

    @Test
    fun mapProviderMissingUriThrows() {
        val provider = MapDepthProvider(MapImageLoader { error("loader must not be called") })
        try {
            provider.depthFor(frame(), AppDepthMode.MAP, null)
            fail("expected DepthMapRejectedException")
        } catch (_: DepthMapRejectedException) {
            // expected
        }
    }

    // ---------------- ModelDepthProvider throttle / failure ----------------

    private class FakeModelSession(
        private val depthValue: Float = 0.5f,
        private val fail: Boolean = false,
    ) : ModelDepthSession {
        var estimates = 0
        var closed = false
        override val backend: String = "fake-midas"

        override fun estimate(frame: FramePixels): ModelInference {
            estimates++
            if (fail) throw IllegalStateException("LiteRT dispatch failed")
            return ModelInference(
                depth01 = FloatArray(frame.width * frame.height) { depthValue },
                backend = backend,
                elapsedMs = 12L,
            )
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun modelProviderThrottlesReuseAndResetsOnGeneration() {
        var now = 0L
        val session = FakeModelSession()
        var factories = 0
        val provider = ModelDepthProvider(
            sessionFactory = { factories++; session },
            clock = { now },
            throttleMs = 120L,
        )
        val f = frame()

        val first = provider.depthFor(f, AppDepthMode.MODEL, null)
        assertEquals(1, session.estimates)
        assertEquals("fake-midas", first.backend)
        assertEquals(12L, first.elapsedMs)

        // 50ms 后：120ms 节流窗口内复用，不重新推理。
        now = 50L
        val second = provider.depthFor(f, AppDepthMode.MODEL, null)
        assertEquals(1, session.estimates)
        assertTrue(first.depth!!.contentEquals(second.depth))

        // reset（seek / 换源 / 模式切换）后立即重推理。
        provider.resetDepth()
        now = 200L
        val third = provider.depthFor(f, AppDepthMode.MODEL, null)
        assertEquals(2, session.estimates)
        assertEquals(32, third.depth!!.size)
    }

    @Test
    fun modelProviderFailureIsControlledAndSessionClosed() {
        val session = FakeModelSession(fail = true)
        val provider = ModelDepthProvider(
            sessionFactory = { session },
            clock = { 0L },
        )
        try {
            provider.depthFor(frame(), AppDepthMode.MODEL, null)
            fail("expected ModelDepthUnavailableException")
        } catch (expected: ModelDepthUnavailableException) {
            // 路由捕获后回退 QUICK + model_unavailable。
        }
        assertTrue(session.closed)
    }
}
