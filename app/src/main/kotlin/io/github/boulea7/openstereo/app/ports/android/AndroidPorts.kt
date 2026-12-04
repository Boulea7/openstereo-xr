package io.github.boulea7.openstereo.app.ports.android

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.ports.AudioPort
import io.github.boulea7.openstereo.app.ports.AudioPortFactory
import io.github.boulea7.openstereo.app.ports.CheckpointStore
import io.github.boulea7.openstereo.app.ports.Clock
import io.github.boulea7.openstereo.app.ports.DepthEngineFactory
import io.github.boulea7.openstereo.app.ports.DepthEnginePort
import io.github.boulea7.openstereo.app.ports.DepthResult
import io.github.boulea7.openstereo.app.ports.FramePixels
import io.github.boulea7.openstereo.app.ports.FrameScheduler
import io.github.boulea7.openstereo.app.ports.MediaFrameSource
import io.github.boulea7.openstereo.app.ports.MediaOpenResult
import io.github.boulea7.openstereo.app.ports.MediaSourceFactory
import io.github.boulea7.openstereo.audio.createMovieAudio
import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.data.OpenSettingsStore
import io.github.boulea7.openstereo.depth.DepthEngineRouter
import io.github.boulea7.openstereo.depth.AndroidMonocularModelSession
import io.github.boulea7.openstereo.depth.ImageDecoderMapImageLoader
import io.github.boulea7.openstereo.depth.MapDepthProvider
import io.github.boulea7.openstereo.depth.ModelDepthProvider
import io.github.boulea7.openstereo.depth.QuickDepthProvider
import io.github.boulea7.openstereo.depth.MonocularDepth
import io.github.boulea7.openstereo.media.openMedia
import io.github.boulea7.openstereo.media.stereoTrackLayout
import io.github.boulea7.openstereo.media.openStreamingVideo
import java.util.WeakHashMap
import java.util.concurrent.Executors

/** 生产时钟：Android 单调时钟 + 墙钟。 */
class AndroidClock : Clock {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    override fun nowMillis(): Long = System.currentTimeMillis()
}

/**
 * 基于 [Handler] 的调度器。默认主线程 Looper（与 vendored MovieAudio 的
 * 主线程契约一致）；[wrap] 缓存 lambda→Runnable 以便 [removeCallbacks]
 * 精确移除控制器的渲染循环句柄。
 */
class HandlerFrameScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : FrameScheduler {
    private val wrappers = WeakHashMap<() -> Unit, Runnable>()

    override fun post(action: () -> Unit) {
        handler.post(wrap(action))
    }

    override fun postDelayed(delayMs: Long, action: () -> Unit) {
        handler.postDelayed(wrap(action), delayMs.coerceAtLeast(0L))
    }

    override fun removeCallbacks(action: () -> Unit) {
        wrappers.remove(action)?.let { handler.removeCallbacks(it) }
    }

    override fun shutdown() {
        handler.removeCallbacksAndMessages(null)
        wrappers.clear()
    }

    private fun wrap(action: () -> Unit): Runnable =
        wrappers.getOrPut(action) { Runnable { action() } }
}

/**
 * 检查点存储适配器（WP7 起委托 [OpenSettingsStore]）：
 * SharedPreferences 文件 `openstereo_settings`，全字段经 [ResumeEntryCodec]
 * 蛇形键编解码（见 [OpenSettingsStore]）。URI 授权校验沿用持久化 URI 权限
 * 口径；`android.resource` 样片始终可访问。
 */
class PrefsCheckpointStore(context: Context) : CheckpointStore {
    private val appContext = context.applicationContext
    private val settings = OpenSettingsStore(appContext)

    override fun load(): OpenResumeEntry? = settings.load()

    override fun loadProfile(uri: String): OpenResumeEntry? = settings.loadProfile(uri)

    override fun save(entry: OpenResumeEntry) {
        settings.save(entry)
    }

    override fun clear() {
        appContext.getSharedPreferences(OpenSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    override fun isUriAccessible(uri: String): Boolean {
        if (uri.startsWith("android.resource://")) return true
        return try {
            appContext.contentResolver.persistedUriPermissions.any {
                it.uri.toString() == uri && it.isReadPermission
            }
        } catch (_: RuntimeException) {
            false
        }
    }
}

/**
 * 媒体源适配器：把 WP2 vendored 的 [openMedia]（ImageDecoder /
 * MediaMetadataRetriever 兜底）与 [openStreamingVideo]（MediaCodec 主路径）
 * 包成控制器端口。打开首帧在单线程守护 executor 上解码，取帧在调度线程同步进行。
 */
class AndroidMediaFrameSource(private val context: Context) : MediaFrameSource {
    private val appContext = context.applicationContext
    private val openExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "openstereo-media-open").apply { isDaemon = true }
    }

    private var media: io.github.boulea7.openstereo.media.MediaInput? = null
    private var streaming: io.github.boulea7.openstereo.media.StreamingVideo? = null
    private var mediaUri: Uri? = null

    override var duration: Long = 0L
        private set
    override var hasAudioTrack: Boolean = false
        private set
    override var isVideo: Boolean = false
        private set

    override fun open(uriString: String, videoHint: Boolean?, callback: (MediaOpenResult) -> Unit) {
        val uri = Uri.parse(uriString)
        mediaUri = uri
        openExecutor.execute {
            try {
                val source = openMedia(appContext, uri, videoHint)
                media = source
                duration = source.durationMs
                isVideo = source.video
                hasAudioTrack = source.hasAudio
                val edge = if (source.video) VIDEO_EDGE else PHOTO_EDGE
                val bitmap = source.frame(0L, edge)
                try {
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    callback(
                        MediaOpenResult.Opened(
                            durationMs = duration,
                            isVideo = isVideo,
                            hasAudioTrack = hasAudioTrack,
                            title = displayName(uri) ?: uri.lastPathSegment.orEmpty(),
                            firstFrame = FramePixels(bitmap.width, bitmap.height, pixels),
                            layoutHint = if (isVideo) packedLayout(uri) else null,
                        ),
                    )
                } finally {
                    bitmap.recycle()
                }
            } catch (t: Throwable) {
                callback(MediaOpenResult.Failed(errorKeyFor(t)))
            }
        }
    }

    override fun renderAt(timeMs: Long, exact: Boolean): FramePixels? {
        val source = media ?: return null
        val edge = when {
            !source.video -> PHOTO_EDGE
            exact -> VIDEO_EDGE
            else -> ADAPTIVE_EDGE
        }
        val bitmap = try {
            if (source.video && !exact) {
                val decoder = streaming ?: openStreamingVideo(appContext, mediaUri!!).also { streaming = it }
                decoder.frame(timeMs, edge)
            } else {
                source.frame(timeMs, edge)
            }
        } catch (_: Throwable) {
            // MediaCodec 字节缓冲路径不可用时回退 MediaMetadataRetriever。
            runCatching { streaming?.close() }
            streaming = null
            source.frame(timeMs, VIDEO_EDGE)
        }
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            FramePixels(bitmap.width, bitmap.height, pixels)
        } finally {
            bitmap.recycle()
        }
    }

    override fun close() {
        runCatching { streaming?.close() }
        runCatching { media?.close() }
        streaming = null
        media = null
        openExecutor.shutdown()
    }

    private fun packedLayout(uri: Uri) = runCatching {
        appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
            fd.createInputStream().use { stream -> stereoTrackLayout(stream.channel, fd.startOffset, fd.length) }
        }
    }.getOrNull()

    private fun displayName(uri: Uri): String? = try {
        appContext.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Throwable) {
        null
    }

    private fun errorKeyFor(t: Throwable): String =
        if (t.message?.contains("frame limit", ignoreCase = true) == true) {
            OpenStereoController.ERR_FRAME_LIMIT
        } else {
            OpenStereoController.ERR_MEDIA_UNREADABLE
        }

    private companion object {
        const val PHOTO_EDGE = 1024
        const val VIDEO_EDGE = 640
        const val ADAPTIVE_EDGE = 384
    }
}

class AndroidMediaSourceFactory(private val context: Context) : MediaSourceFactory {
    override fun create(): MediaFrameSource = AndroidMediaFrameSource(context)
}

/**
 * 深度引擎适配器：MODEL 档懒创建 [MonocularDepth]（GPU→XNNPACK→CPU 三级
 * 回退在 vendored 内核内），把归一化逆深度转回 0..255 IntArray；
 * MAP 档用 [openMedia] 读用户灰度图并缩放到帧尺寸取亮度。
 */
class AndroidDepthEngine(private val context: Context) : DepthEnginePort {
    private val appContext = context.applicationContext
    private var model: MonocularDepth? = null

    override val backendName: String
        get() = model?.backend ?: "quick"

    override fun depthFor(frame: FramePixels, mode: DepthMode, mapUri: String?): DepthResult {
        val started = SystemClock.elapsedRealtime()
        val ints = when (mode) {
            DepthMode.QUICK -> error("QUICK depth is computed inside StereoConverter")
            DepthMode.MODEL -> {
                val engine = model ?: MonocularDepth(appContext).also { model = it }
                val bitmap = Bitmap.createBitmap(
                    frame.pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888,
                )
                try {
                    val floats = engine.estimate(bitmap)
                    IntArray(floats.size) { index ->
                        ((floats[index].coerceIn(0f, 1f)) * 255f + 0.5f).toInt()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            DepthMode.MAP -> loadMapDepth(frame, mapUri)
        }
        return DepthResult(ints, backendName, SystemClock.elapsedRealtime() - started)
    }

    private fun loadMapDepth(frame: FramePixels, mapUri: String?): IntArray {
        require(!mapUri.isNullOrBlank()) { "MAP depth requires a map uri" }
        val source = openMedia(appContext, Uri.parse(mapUri), videoHint = false)
        try {
            val mapBitmap = source.frame(0L, PHOTO_EDGE)
            val scaled = if (mapBitmap.width == frame.width && mapBitmap.height == frame.height) {
                mapBitmap
            } else {
                Bitmap.createScaledBitmap(mapBitmap, frame.width, frame.height, true)
            }
            try {
                val pixels = IntArray(frame.width * frame.height)
                scaled.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
                return IntArray(pixels.size) { index ->
                    val color = pixels[index]
                    ((color shr 16 and 255) * 0.299f +
                        (color shr 8 and 255) * 0.587f +
                        (color and 255) * 0.114f).toInt().coerceIn(0, 255)
                }
            } finally {
                if (scaled !== mapBitmap) scaled.recycle()
                mapBitmap.recycle()
            }
        } finally {
            source.close()
        }
    }

    override fun close() {
        runCatching { model?.close() }
        model = null
    }

    private companion object {
        const val PHOTO_EDGE = 1024
    }
}

class AndroidDepthEngineFactory(private val context: Context) : DepthEngineFactory {
    override fun create(): DepthEnginePort = AndroidDepthEngine(context)
}

/**
 * WP7 生产深度路由工厂：[DepthEngineRouter] 按控制器传入的模式选择
 * QUICK（冻结先验）/ MODEL（专用线程 MiDaS + 120ms 节流复用）/
 * MAP（ImageDecoder 灰度图 + ±2% 门禁）；任一提供者受控失败时路由回退
 * QUICK 并经 [onFallback] 把错误键交控制器置错误态 / 切回 QUICK。
 */
class AndroidDepthRouterFactory(
    private val context: Context,
    private val onFallback: (errorKey: String) -> Unit = {},
) : DepthEngineFactory {
    private val appContext = context.applicationContext

    override fun create(): DepthEnginePort = DepthEngineRouter(
        quick = QuickDepthProvider(),
        model = ModelDepthProvider(
            sessionFactory = { AndroidMonocularModelSession(appContext) },
            throttleMs = 0L, // The controller schedules inference and invalidates cached maps on cuts.
        ),
        map = MapDepthProvider(ImageDecoderMapImageLoader(appContext)),
        onFallback = onFallback,
    )
}

/**
 * 音频端口适配器：转发 vendored [createMovieAudio]（MediaPlayer + 焦点 + 时钟）。
 * MovieAudio 的命令契约在主线程（见 MovieAudio.mainThread 检查），而 WP6 起控制器
 * 串行逻辑跑在 `openstereo-stereo-frames` HandlerThread，故所有调用经
 * [io.github.boulea7.openstereo.app.AndroidMainBridge] 切回主线程；
 * 回调由 MovieAudio 在主线程发出，控制器侧再经 scheduler.post 回到帧线程。
 */
class AndroidAudioPort(private val context: Context) : AudioPort {
    override var onInterrupted: ((positionMs: Long) -> Unit)? = null
    override var onEnded: ((positionMs: Long) -> Unit)? = null

    private val transport = createMovieAudio(
        context.applicationContext,
        forceSilent = false,
        onInterrupted = { time -> onInterrupted?.invoke(time) },
        onEnded = { time -> onEnded?.invoke(time) },
    )

    override fun prepare(uri: String, onReady: (available: Boolean) -> Unit) {
        io.github.boulea7.openstereo.app.AndroidMainBridge.runBlockingOnMain {
            transport.prepare(Uri.parse(uri), onReady)
        }
    }

    override fun play(positionMs: Long): Boolean =
        io.github.boulea7.openstereo.app.AndroidMainBridge.runBlockingOnMain {
            transport.play(positionMs)
        }

    override fun pause() {
        io.github.boulea7.openstereo.app.AndroidMainBridge.runBlockingOnMain { transport.pause() }
    }

    override fun seekTo(positionMs: Long) {
        io.github.boulea7.openstereo.app.AndroidMainBridge.runBlockingOnMain { transport.seekTo(positionMs) }
    }

    override fun setMuted(muted: Boolean) {
        io.github.boulea7.openstereo.app.AndroidMainBridge.runBlockingOnMain { transport.setMuted(muted) }
    }

    override fun positionMs(): Long? =
        io.github.boulea7.openstereo.app.AndroidMainBridge.runBlockingOnMain { transport.positionMs() }

    override fun release() {
        io.github.boulea7.openstereo.app.AndroidMainBridge.runBlockingOnMain { transport.close() }
    }
}

class AndroidAudioPortFactory(private val context: Context) : AudioPortFactory {
    override fun create(): AudioPort = AndroidAudioPort(context)
}

/** 生产环境控制器装配（OpenApplication 持有进程级单例）。 */
object OpenStereoControllers {
    fun create(context: Context): OpenStereoController {
        val appContext = context.applicationContext
        val depthFactory = AndroidDepthRouterFactory(appContext)
        return OpenStereoController(
            // WP6：控制器串行逻辑走专用 stereo-frames HandlerThread；音频端口
            // 内部经 AndroidMainBridge 回到主线程满足 MovieAudio 契约。
            scheduler = io.github.boulea7.openstereo.app.ProductionFrameScheduler(),
            clock = AndroidClock(),
            checkpoints = PrefsCheckpointStore(appContext),
            mediaSources = AndroidMediaSourceFactory(appContext),
            depthEngines = depthFactory,
            depthExecutor = Executors.newSingleThreadExecutor { work ->
                Thread(work, "openstereo-depth-requests").apply { isDaemon = true }
            },
            audioPorts = AndroidAudioPortFactory(appContext),
            sampleUriBuilder = { kind ->
                "android.resource://${appContext.packageName}/raw/${kind.rawName}"
            },
        )
    }
}
