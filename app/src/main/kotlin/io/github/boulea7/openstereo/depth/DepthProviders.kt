package io.github.boulea7.openstereo.depth

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import io.github.boulea7.openstereo.app.DepthMode as AppDepthMode
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.ports.DepthEnginePort
import io.github.boulea7.openstereo.app.ports.DepthResult
import io.github.boulea7.openstereo.app.ports.FramePixels
import io.github.boulea7.openstereo.core.DepthThrottlePolicy
import io.github.boulea7.openstereo.core.LatestDepthCache
import io.github.boulea7.openstereo.media.openMedia
import io.github.boulea7.openstereo.stereo.StereoConverter
import java.util.concurrent.Executors

/**
 * 用户自备灰度深度图的宽高比门禁（WP7 纯函数，SPEC §3 / §6.4）。
 *
 * 深度图必须与照片同宽高比，允许 ±2% 相对偏差（边界 0.98 / 1.02 视为通过，
 * 与控制器 `MAP_ASPECT_TOLERANCE = 0.02` 同口径）；任何非正尺寸返回 false。
 */
object DepthMapPolicy {
    const val ASPECT_TOLERANCE = 0.02

    fun aspectOk(photoWidth: Int, photoHeight: Int, mapWidth: Int, mapHeight: Int): Boolean {
        if (photoWidth <= 0 || photoHeight <= 0 || mapWidth <= 0 || mapHeight <= 0) return false
        val photoAspect = photoWidth.toDouble() / photoHeight
        val mapAspect = mapWidth.toDouble() / mapHeight
        val deviation = kotlin.math.abs(mapAspect / photoAspect - 1.0)
        // 1e-9 吸收 98/100、102/100 这类边界的浮点舍入。
        return deviation <= ASPECT_TOLERANCE + 1e-9
    }
}

/** 深度引擎可选的重置缝：模式切换 / seek / 换源时清空节流与复用缓存。 */
interface ResettableDepthEngine {
    fun resetDepth()
}

/** 深度图宽高比不符或解码失败的受控异常（路由据此回退并报 map_aspect）。 */
class DepthMapRejectedException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

/** MiDaS 初始化 / 推理失败的受控异常（路由据此回退 QUICK 并报 model_unavailable）。 */
class ModelDepthUnavailableException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

/**
 * QUICK 档深度提供者（WP7）：直接复用冻结内核
 * [StereoConverter.estimateRow] 的色彩 / 纹理 / 位置先验，逐行生成归一化
 * 逆深度（0 远 1 近），再量化为 0..255 灰度 IntArray。零模型、零资产、
 * 纯 Kotlin 像素数学，JVM 可确定性测试。
 */
class QuickDepthProvider : DepthEnginePort {

    override val backendName: String = BACKEND_LABEL

    /** 生成与帧同尺寸的归一化逆深度 FloatArray（白近黑远语义）。 */
    fun inverseDepth(frame: FramePixels): FloatArray {
        val w = frame.width
        val h = frame.height
        require(w > 0 && h > 0) { "frame dimensions must be positive: ${w}x$h" }
        require(w.toLong() * h == frame.pixels.size.toLong()) {
            "pixels size ${frame.pixels.size} != ${w}x$h"
        }
        val result = FloatArray(w * h)
        val rowDepth = FloatArray(w)
        for (y in 0 until h) {
            StereoConverter.estimateRow(frame.pixels, w, h, y, rowDepth)
            val rowStart = y * w
            for (x in 0 until w) {
                result[rowStart + x] = rowDepth[x].coerceIn(0f, 1f)
            }
        }
        return result
    }

    override fun depthFor(frame: FramePixels, mode: AppDepthMode, mapUri: String?): DepthResult {
        val startedNanos = System.nanoTime()
        val floats = inverseDepth(frame)
        val ints = IntArray(floats.size) { index ->
            ((floats[index]) * 255f + 0.5f).toInt().coerceIn(0, 255)
        }
        val elapsedMs = (System.nanoTime() - startedNanos) / MILLIS_PER_NANOS
        return DepthResult(ints, backendName, elapsedMs)
    }

    override fun close() = Unit

    companion object {
        const val BACKEND_LABEL = "quick-prior"
        private const val MILLIS_PER_NANOS = 1_000_000L
    }
}

/** 一次端侧模型推理的归一化逆深度输出（会话缝返回）。 */
data class ModelInference(
    val depth01: FloatArray,
    val backend: String,
    val elapsedMs: Long,
    val standardSeparation: Float = 0.0055f,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ModelInference) return false
        return backend == other.backend && elapsedMs == other.elapsedMs && standardSeparation == other.standardSeparation &&
            depth01.contentEquals(other.depth01)
    }

    override fun hashCode(): Int =
        31 * (31 * (backend.hashCode() + 31 * elapsedMs.hashCode()) + depth01.contentHashCode()) + standardSeparation.hashCode()
}

/**
 * 端侧模型会话接口：生产实现 [AndroidMonocularModelSession] 把
 * [MonocularDepth] 的创建 / 推理 / 释放固定在专用单线程（GPU delegate
 * 要求同线程）；JVM 测试注入假会话模拟成功 / 受控失败。
 */
interface ModelDepthSession : AutoCloseable {
    val backend: String
    fun estimate(frame: FramePixels): ModelInference
}

/** Creates, invokes and closes each LiteRT delegate on its owning thread. */
class AndroidMonocularModelSession(private val context: Context) : ModelDepthSession {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "openstereo-depth").apply { isDaemon = true }
    }

    @Volatile
    private var model: MonocularDepth? = null
    private val candidates = NeuralModel.entries.iterator()

    @Volatile
    override var backend: String = "model-starting"
        private set

    override fun estimate(frame: FramePixels): ModelInference {
        return try {
            executor.submit<ModelInference> {
                val started = SystemClock.elapsedRealtime()
                val bitmap = Bitmap.createBitmap(frame.pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888)
                try {
                    estimateOnWorker(bitmap, started)
                } finally {
                    bitmap.recycle()
                }
            }.get()
        } catch (t: Throwable) {
            throw ModelDepthUnavailableException("On-device model session failed", t.cause ?: t)
        }
    }

    private fun estimateOnWorker(bitmap: Bitmap, started: Long): ModelInference {
        var cause: Throwable? = null
        while (model != null || candidates.hasNext()) {
            try {
                val runner = model ?: MonocularDepth(appContext, candidates.next()).also { model = it }
                val depth = runner.estimate(bitmap)
                backend = "${runner.modelLabel} · ${runner.backend}"
                return ModelInference(depth, backend, SystemClock.elapsedRealtime() - started, runner.defaultSeparation)
            } catch (e: Exception) {
                cause = e
            } catch (e: LinkageError) {
                cause = e
            }
            // Never switch away from a working delegate. Advance only after this model exhausts its backends.
            model?.close()
            model = null
        }
        throw ModelDepthUnavailableException("No verified on-device depth model is available", cause)
    }

    override fun close() {
        try {
            executor.submit {
                runCatching { model?.close() }
                model = null
            }.get()
        } catch (_: Throwable) {
            // 关闭路径不抛到控制器。
        } finally {
            executor.shutdown()
        }
    }
}

/**
 * MODEL 档深度提供者（WP7）：持有 [ModelDepthSession]（生产为专用线程上的
 * [MonocularDepth]），并内置与 vendored `FrameDepth` 同口径的
 * 120 ms 节流 + 单槽邻近复用 + 尺寸 / 代际 reset（[DepthThrottlePolicy] /
 * [LatestDepthCache]）。回传实际 backend 标签与单次推理 ms；会话初始化 /
 * 文件 / 推理失败受控抛 [ModelDepthUnavailableException]，由路由回退 QUICK。
 */
class ModelDepthProvider(
    private val sessionFactory: () -> ModelDepthSession,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val throttleMs: Long = DepthThrottlePolicy.DEFAULT_MIN_INTERVAL_MS,
) : DepthEnginePort, ResettableDepthEngine {

    private val throttle = DepthThrottlePolicy(clock, throttleMs)
    private val cache = LatestDepthCache<IntArray>()

    private var session: ModelDepthSession? = null
    private var generation = 0L
    private var lastBackend: String = "model-unavailable"
    private var lastElapsedMs: Long = 0L
    private var lastSeparation = 0.0055f

    override val backendName: String get() = lastBackend

    override fun resetDepth() {
        generation++
        throttle.reset()
        cache.clear()
    }

    override fun depthFor(frame: FramePixels, mode: AppDepthMode, mapUri: String?): DepthResult {
        val sizeKey = "${frame.width}x${frame.height}"
        val cached = cache.get()
        if (cached != null && !throttle.shouldRequest(sizeKey, generation)) {
            // 120ms 节流窗口内复用最近深度与回执。
            return DepthResult(cached, lastBackend, lastElapsedMs, lastSeparation)
        }

        val started = clock()
        val current = session ?: sessionFactory().also { session = it }
        val inference = try {
            current.estimate(frame)
        } catch (t: Throwable) {
            // 坏会话不保留：关闭后下次调用重新创建；异常交给路由回退。
            runCatching { current.close() }
            if (session === current) session = null
            throw if (t is ModelDepthUnavailableException) t else ModelDepthUnavailableException(
                "MiDaS inference failed", t,
            )
        }

        val ints = IntArray(inference.depth01.size) { index ->
            ((inference.depth01[index].coerceIn(0f, 1f)) * 255f + 0.5f).toInt().coerceIn(0, 255)
        }
        lastBackend = inference.backend
        lastSeparation = inference.standardSeparation
        lastElapsedMs = inference.elapsedMs.coerceAtLeast(clock() - started).coerceAtLeast(0L)
        throttle.markRequested(sizeKey, generation, clock())
        cache.put(ints)
        return DepthResult(ints, lastBackend, lastElapsedMs, lastSeparation)
    }

    override fun close() {
        runCatching { session?.close() }
        session = null
        cache.clear()
    }
}

/** 外部灰度深度图加载结果：原生尺寸 + ARGB 像素（亮度化与缩放由 provider 做）。 */
data class MapImage(
    val width: Int,
    val height: Int,
    val argb: IntArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MapImage) return false
        return width == other.width && height == other.height && argb.contentEquals(other.argb)
    }

    override fun hashCode(): Int = 31 * (31 * width + height) + argb.contentHashCode()
}

/** 深度图加载接缝：生产用 ImageDecoder / MediaInput 读 SAF content URI。 */
fun interface MapImageLoader {
    fun load(uri: String): MapImage
}

/**
 * MAP 档深度提供者（WP7）：经 [MapImageLoader]（生产为 ImageDecoder 路径）
 * 读用户自备灰度图，先用纯函数 [DepthMapPolicy.aspectOk] 判 ±2% 宽高比，
 * 失败抛 [DepthMapRejectedException]（路由报 map_aspect）；通过后把亮度
 * （Rec.601）最近邻采样到帧尺寸，白近黑远，按 URI 缓存。
 */
class MapDepthProvider(
    private val imageLoader: MapImageLoader,
) : DepthEnginePort, ResettableDepthEngine {

    private var cachedUri: String? = null
    private var cachedDepth: IntArray? = null

    override val backendName: String = BACKEND_LABEL

    override fun resetDepth() {
        cachedUri = null
        cachedDepth = null
    }

    override fun depthFor(frame: FramePixels, mode: AppDepthMode, mapUri: String?): DepthResult {
        val uri = mapUri?.takeIf { it.isNotBlank() }
            ?: throw DepthMapRejectedException("MAP depth requires a map uri")
        val cached = cachedDepth?.takeIf {
            cachedUri == uri && it.size == frame.width * frame.height
        }
        if (cached != null) return DepthResult(cached, backendName, 0L)

        val image = try {
            imageLoader.load(uri)
        } catch (t: Throwable) {
            throw DepthMapRejectedException("Depth map could not be decoded", t)
        }
        if (!DepthMapPolicy.aspectOk(frame.width, frame.height, image.width, image.height)) {
            throw DepthMapRejectedException(
                "Depth map aspect ${image.width}x${image.height} does not match photo ${frame.width}x${frame.height}",
            )
        }

        val gray = resampleLuminance(image, frame.width, frame.height)
        cachedUri = uri
        cachedDepth = gray
        return DepthResult(gray, backendName, 0L)
    }

    override fun close() {
        cachedDepth = null
        cachedUri = null
    }

    /** 最近邻亮度采样到目标尺寸（深度图为对齐灰度，无需双线性）。 */
    internal fun resampleLuminance(image: MapImage, targetWidth: Int, targetHeight: Int): IntArray {
        val out = IntArray(targetWidth * targetHeight)
        for (y in 0 until targetHeight) {
            val srcY = (y.toLong() * image.height / targetHeight).toInt().coerceIn(0, image.height - 1)
            for (x in 0 until targetWidth) {
                val srcX = (x.toLong() * image.width / targetWidth).toInt().coerceIn(0, image.width - 1)
                val color = image.argb[srcY * image.width + srcX]
                val luminance = (
                    ((color shr 16) and 255) * 0.299f +
                        ((color shr 8) and 255) * 0.587f +
                        (color and 255) * 0.114f
                    ).toInt().coerceIn(0, 255)
                out[y * targetWidth + x] = luminance
            }
        }
        return out
    }

    companion object {
        const val BACKEND_LABEL = "external-depth-map"
    }
}

/** 生产深度图加载器：复用 vendored [openMedia] 的 ImageDecoder / Retriever 图片路径。 */
class ImageDecoderMapImageLoader(private val context: Context) : MapImageLoader {
    private val appContext = context.applicationContext

    override fun load(uri: String): MapImage {
        val source = openMedia(appContext, Uri.parse(uri), videoHint = false)
        try {
            val bitmap = source.frame(0L, MAP_EDGE)
            try {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                return MapImage(bitmap.width, bitmap.height, pixels)
            } finally {
                bitmap.recycle()
            }
        } finally {
            source.close()
        }
    }

    private companion object {
        const val MAP_EDGE = 1024
    }
}

/**
 * 深度引擎路由器（WP7）：按 [AppDepthMode] 选择
 * [QuickDepthProvider] / [ModelDepthProvider] / [MapDepthProvider]；
 * MODEL 会话缺失（模型门禁关闭）或任一提供者受控失败时，回退 QUICK 并通过
 * [onFallback] 回传错误键（`model_unavailable` / `map_aspect`），
 * 控制器据此置错误条与状态。路由本身实现 [DepthEnginePort]，可直接作为
 * 控制器的 [io.github.boulea7.openstereo.app.ports.DepthEngineFactory] 产物。
 */
class DepthEngineRouter(
    private val quick: DepthEnginePort,
    private val model: DepthEnginePort? = null,
    private val map: DepthEnginePort? = null,
    private val onFallback: (errorKey: String) -> Unit = {},
) : DepthEnginePort {

    @Volatile
    var routedMode: AppDepthMode? = null
        private set

    @Volatile
    var lastFallbackKey: String? = null
        private set

    override val backendName: String
        get() = providerFor(routedMode ?: AppDepthMode.QUICK).backendName

    /** 按模式选择提供者；门禁缺失的 MODEL/MAP 落到 QUICK。 */
    fun providerFor(mode: AppDepthMode): DepthEnginePort = when (mode) {
        AppDepthMode.QUICK -> quick
        AppDepthMode.MODEL -> model ?: quick
        AppDepthMode.MAP -> map ?: quick
    }

    override fun depthFor(frame: FramePixels, mode: AppDepthMode, mapUri: String?): DepthResult {
        if (mode != routedMode) {
            (providerFor(mode) as? ResettableDepthEngine)?.resetDepth()
            routedMode = mode
        }

        // 模型门禁关闭仍请求 MODEL：受控回退并报 model_unavailable。
        if (mode == AppDepthMode.MODEL && model == null) {
            return fallback(OpenStereoController.ERR_MODEL_UNAVAILABLE, frame)
        }
        if (mode == AppDepthMode.MAP && map == null) {
            return fallback(OpenStereoController.ERR_MAP_ASPECT, frame)
        }

        val target = providerFor(mode)
        return try {
            target.depthFor(frame, mode, mapUri)
        } catch (_: Throwable) {
            val key = when (mode) {
                AppDepthMode.MODEL -> OpenStereoController.ERR_MODEL_UNAVAILABLE
                AppDepthMode.MAP -> OpenStereoController.ERR_MAP_ASPECT
                AppDepthMode.QUICK -> OpenStereoController.ERR_MEDIA_UNREADABLE
            }
            fallback(key, frame)
        }
    }

    private fun fallback(errorKey: String, frame: FramePixels): DepthResult {
        lastFallbackKey = errorKey
        onFallback(errorKey)
        // QUICK 先验是纯 Kotlin、不依赖资产，作为最终兜底不再抛错。
        return quick.depthFor(frame, AppDepthMode.QUICK, null).copy(fallbackKey = errorKey)
    }

    override fun close() {
        runCatching { quick.close() }
        runCatching { model?.close() }
        runCatching { map?.close() }
    }
}

/** MiDaS 模型资产门禁：构建期 staged 的权重是否在 assets 清单 / 可打开。 */
object DepthModelGate {
    const val ZIPDEPTH_ASSET_NAME = "zipdepth_base_512x288_fp16.tflite"
    const val MODEL_ASSET_NAME = "midas_small_256_fp16.tflite"

    /** 纯函数：assets 条目集合中是否包含固定模型文件名。 */
    fun isStaged(assetNames: Collection<String>): Boolean =
        assetNames.any { it.substringAfterLast('/') in setOf(ZIPDEPTH_ASSET_NAME, MODEL_ASSET_NAME) }

    /** 生产检查：APK assets 内模型可 openFd 且非空（noCompress tflite）。 */
    fun isAvailable(context: Context): Boolean = listOf(ZIPDEPTH_ASSET_NAME, MODEL_ASSET_NAME).any { name ->
        runCatching { context.assets.openFd(name).use { it.declaredLength > 0L } }.getOrDefault(false)
    }
}
