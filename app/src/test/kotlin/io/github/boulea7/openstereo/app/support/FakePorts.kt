package io.github.boulea7.openstereo.app.support

import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.SampleKind
import io.github.boulea7.openstereo.app.ports.AudioPort
import io.github.boulea7.openstereo.app.ports.AudioPortFactory
import io.github.boulea7.openstereo.app.ports.DepthEngineFactory
import io.github.boulea7.openstereo.app.ports.DepthEnginePort
import io.github.boulea7.openstereo.app.ports.DepthResult
import io.github.boulea7.openstereo.app.ports.FramePixels
import io.github.boulea7.openstereo.app.ports.MediaFrameSource
import io.github.boulea7.openstereo.app.ports.MediaOpenResult
import io.github.boulea7.openstereo.app.ports.MediaSourceFactory
import io.github.boulea7.openstereo.i18n.OpenI18n

/** 可脚本化的媒体源假实现：可挂起打开回调、返回脚本结果、记录取帧。 */
class FakeMediaFrameSource : MediaFrameSource {
    var openCount: Int = 0
        private set
    var closeCount: Int = 0
        private set
    var closed: Boolean = false
        private set
    var lastUri: String? = null
        private set
    var lastVideoHint: Boolean? = null
        private set

    /** true=open 同步回调；false=等待测试调用 [complete]。 */
    var autoComplete: Boolean = true
    var scriptedResult: MediaOpenResult? = null

    override var duration: Long = 60_000L
    override var hasAudioTrack: Boolean = true
    override var isVideo: Boolean = true
    var title: String = "fake-media"
    var frameWidth: Int = 32
    var frameHeight: Int = 24
    var framePixels: IntArray? = null
    var renderException: RuntimeException? = null

    data class RenderCall(val timeMs: Long, val exact: Boolean)
    val renderCalls = mutableListOf<RenderCall>()

    private var pendingCallback: ((MediaOpenResult) -> Unit)? = null

    override fun open(uri: String, videoHint: Boolean?, callback: (MediaOpenResult) -> Unit) {
        openCount++
        lastUri = uri
        lastVideoHint = videoHint
        val result = scriptedResult ?: defaultOpened(uri)
        if (autoComplete) {
            callback(result)
        } else {
            pendingCallback = callback
        }
    }

    /** 挂起模式下由测试投递打开结果。 */
    fun complete(result: MediaOpenResult = scriptedResult ?: defaultOpened(lastUri.orEmpty())) {
        val callback = pendingCallback ?: error("FakeMediaFrameSource has no pending open")
        pendingCallback = null
        callback(result)
    }

    private fun defaultOpened(uri: String): MediaOpenResult {
        val w = frameWidth
        val h = frameHeight
        val pixels = framePixels?.copyOf() ?: IntArray(w * h) { index ->
            // 不透明、随索引变化的确定性像素，保证合成后左右半幅可区分。
            0xFF000000.toInt() or ((index * 7) and 0xFF) or (((index * 13) and 0xFF) shl 8)
        }
        return MediaOpenResult.Opened(
            durationMs = duration,
            isVideo = isVideo,
            hasAudioTrack = hasAudioTrack,
            title = title.ifBlank { uri.substringAfterLast('/') },
            firstFrame = FramePixels(w, h, pixels),
        )
    }

    override fun renderAt(timeMs: Long, exact: Boolean): FramePixels? {
        renderCalls.add(RenderCall(timeMs, exact))
        renderException?.let { throw it }
        val w = frameWidth
        val h = frameHeight
        val pixels = framePixels?.copyOf() ?: IntArray(w * h) { index ->
            0xFF000000.toInt() or (((index + timeMs.toInt()) * 7) and 0xFF)
        }
        return FramePixels(w, h, pixels)
    }

    override fun close() {
        closeCount++
        closed = true
    }
}

/** 按队列返回假源；队列空时新建默认假源。 */
class FakeMediaSourceFactory(
    val sources: ArrayDeque<MediaFrameSource> = ArrayDeque(),
) : MediaSourceFactory {
    var created: Int = 0
        private set

    override fun create(): MediaFrameSource {
        created++
        return sources.removeFirstOrNull() ?: FakeMediaFrameSource()
    }

    fun enqueue(source: MediaFrameSource) {
        sources.addLast(source)
    }
}

/** 可设延迟/失败/后端名的深度引擎假实现。 */
class FakeDepthEngine(
    var backend: String = "fake-quick-engine",
    var elapsedMs: Long = 7L,
    var fail: Boolean = false,
    var resultDepth: IntArray? = null,
) : DepthEnginePort {
    var closed: Boolean = false
        private set

    data class DepthCall(val width: Int, val height: Int, val mode: DepthMode, val mapUri: String?)
    val calls = mutableListOf<DepthCall>()

    override val backendName: String get() = backend

    override fun depthFor(frame: FramePixels, mode: DepthMode, mapUri: String?): DepthResult {
        calls.add(DepthCall(frame.width, frame.height, mode, mapUri))
        if (fail) throw IllegalStateException("fake depth engine failure")
        val depth = resultDepth?.copyOf() ?: IntArray(frame.width * frame.height) { it % 256 }
        return DepthResult(depth, backend, elapsedMs)
    }

    override fun close() {
        closed = true
    }
}

class FakeDepthEngineFactory(val engine: FakeDepthEngine = FakeDepthEngine()) : DepthEngineFactory {
    var created: Int = 0
        private set

    override fun create(): DepthEnginePort {
        created++
        return engine
    }
}

/** 音频端口假实现：记录命令，可脚本化 prepare 失败 / play 失败，可发射焦点与结束回调。 */
class FakeAudioPort : AudioPort {
    override var onInterrupted: ((positionMs: Long) -> Unit)? = null
    override var onEnded: ((positionMs: Long) -> Unit)? = null

    var prepareCalls: Int = 0
        private set
    var preparedUri: String? = null
        private set
    var failPrepare: Boolean = false
    var readyResult: Boolean = true
    var playResult: Boolean = true

    val playPositions = mutableListOf<Long>()
    var pauseCount: Int = 0
        private set
    val seekPositions = mutableListOf<Long>()
    val mutedValues = mutableListOf<Boolean>()
    var released: Boolean = false
        private set

    /** 模拟音频时钟位置；[active] 时 [positionMs] 返回它。 */
    var position: Long? = 0L
    var active: Boolean = false
        private set

    override fun prepare(uri: String, onReady: (available: Boolean) -> Unit) {
        prepareCalls++
        preparedUri = uri
        if (failPrepare) {
            onReady(false)
            return
        }
        onReady(readyResult)
    }

    override fun play(positionMs: Long): Boolean {
        playPositions.add(positionMs)
        active = true
        return playResult
    }

    override fun pause() {
        pauseCount++
        active = false
    }

    override fun seekTo(positionMs: Long) {
        seekPositions.add(positionMs)
        position = positionMs
    }

    override fun setMuted(muted: Boolean) {
        mutedValues.add(muted)
    }

    override fun positionMs(): Long? = if (active) position else null

    override fun release() {
        released = true
        active = false
    }

    fun emitInterrupted(positionMs: Long) {
        onInterrupted?.invoke(positionMs)
    }

    fun emitEnded(positionMs: Long) {
        onEnded?.invoke(positionMs)
    }
}

class FakeAudioPortFactory(val port: FakeAudioPort = FakeAudioPort()) : AudioPortFactory {
    var created: Int = 0
        private set

    override fun create(): AudioPort {
        created++
        return port
    }
}

/** 控制器测试夹具：把全部端口换成确定性假实现，并提供推进/排空工具。 */
class ControllerFixtures {
    val clock = MutableClock()
    val scheduler = ManualScheduler()
    val checkpoints = InMemoryCheckpointStore()

    val media = FakeMediaFrameSource()
    val depth = FakeDepthEngine()
    val audio = FakeAudioPort()

    val mediaFactory = FakeMediaSourceFactory(ArrayDeque<MediaFrameSource>().apply { add(media) })
    val depthFactory = FakeDepthEngineFactory(depth)
    val audioFactory = FakeAudioPortFactory(audio)

    val i18n = OpenI18n(systemLanguage = "en")

    var sampleUriBuilder: (SampleKind) -> String = { kind ->
        "android.resource://test.pkg/raw/${kind.rawName}"
    }

    fun controller(depthExecutor: java.util.concurrent.ExecutorService? = null): io.github.boulea7.openstereo.app.OpenStereoController =
        io.github.boulea7.openstereo.app.OpenStereoController(
            scheduler = scheduler,
            clock = clock,
            checkpoints = checkpoints,
            mediaSources = mediaFactory,
            depthEngines = depthFactory,
            depthExecutor = depthExecutor,
            audioPorts = audioFactory,
            i18n = i18n,
            sampleUriBuilder = sampleUriBuilder,
        )

    /** 执行所有已到期的调度任务。 */
    fun drain() = scheduler.runDue()

    /** 推进时钟与调度虚拟时间并执行到期任务。 */
    fun advance(ms: Long) {
        clock.advance(ms)
        scheduler.advance(ms)
    }

    fun enqueueMedia(source: MediaFrameSource) = mediaFactory.enqueue(source)
}
