package io.github.boulea7.openstereo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import io.github.boulea7.openstereo.app.DepthMode as AppDepthMode
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.RenderedPair
import io.github.boulea7.openstereo.app.SampleKind
import io.github.boulea7.openstereo.app.ports.AudioPort
import io.github.boulea7.openstereo.app.ports.AudioPortFactory
import io.github.boulea7.openstereo.app.ports.CheckpointStore
import io.github.boulea7.openstereo.app.ports.android.AndroidAudioPortFactory
import io.github.boulea7.openstereo.app.ports.android.AndroidClock
import io.github.boulea7.openstereo.app.ports.android.AndroidDepthEngineFactory
import io.github.boulea7.openstereo.app.ports.android.AndroidMediaSourceFactory
import io.github.boulea7.openstereo.app.ports.android.HandlerFrameScheduler
import io.github.boulea7.openstereo.app.ports.android.PrefsCheckpointStore
import io.github.boulea7.openstereo.audio.MovieAudio
import io.github.boulea7.openstereo.data.ResumeEntry
import io.github.boulea7.openstereo.depth.DepthMode as KernelDepthMode

/** SBS 像素对转 Bitmap（androidTest 分析灯标/指纹/左右眼用）。 */
internal fun RenderedPair.toBitmap(): Bitmap =
    Bitmap.createBitmap(pixels, width * 2, height, Bitmap.Config.ARGB_8888)

/** 把 vendored [MovieAudio] 适配到 WP4 的纯端口 [AudioPort]。 */
internal class MovieAudioPort(private val movie: MovieAudio) : AudioPort {
    override var onInterrupted: ((positionMs: Long) -> Unit)? = null
    override var onEnded: ((positionMs: Long) -> Unit)? = null

    override fun prepare(uri: String, onReady: (available: Boolean) -> Unit) {
        movie.prepare(Uri.parse(uri), onReady)
    }

    override fun play(positionMs: Long): Boolean = movie.play(positionMs)
    override fun pause() = movie.pause()
    override fun seekTo(positionMs: Long) = movie.seekTo(positionMs)
    override fun setMuted(muted: Boolean) = movie.setMuted(muted)
    override fun positionMs(): Long? = movie.positionMs()
    override fun release() = movie.close()
}

/** 旧 stereo-viewer 设备测试使用的音频工厂签名（迁移桥接用）。 */
internal typealias MovieAudioFactory = (Context, (Long) -> Unit, (Long) -> Unit) -> MovieAudio

/** 旧 stereo-viewer 设备测试门面：把 stereo-viewer 旧 `ViewerController` 的测试表面
 * （`frame: Bitmap?`、`positionMs`、`audioPositionMs()`、`recent: ResumeEntry?`、
 * `open/enterPlayback/leavePlayback/resumeRecent/openMap/...`）翻译到 WP4
 * [OpenStereoController] 的 StateFlow + 端口架构。测试场景与断言保持不变，
 * 真实驱动的是新控制器与 Android 适配端口。
 */
internal class LegacyViewerFacade(
    val controller: OpenStereoController,
    private val checkpointStore: CheckpointStore,
    val modelAvailable: Boolean = false,
) {
    /** 打开/深度图时的授权记账钩子（ResumePlaybackTest 的隔离 grant 夹具）。 */
    var openHook: ((Uri, Boolean) -> Unit)? = null
    /** forgetRecent 时释放夹具授权的钩子。 */
    var forgetHook: (() -> Unit)? = null

    private var cachedEpoch = -1L
    private var cachedBitmap: Bitmap? = null

    /** 当前帧的 Bitmap 视图；同一 frameEpoch 返回同一实例（保留旧测试的身份比较）。 */
    val frame: Bitmap?
        get() {
            val pair = controller.frames.value ?: return null
            if (pair.epoch != cachedEpoch) {
                cachedEpoch = pair.epoch
                cachedBitmap = pair.toBitmap()
            }
            return cachedBitmap
        }

    val error: String? get() = controller.state.value.errorKey
    val positionMs: Long get() = controller.state.value.positionMs
    fun audioPositionMs(): Long? = controller.audioPositionMs()
    val playing: Boolean get() = controller.state.value.playing
    val hasAudio: Boolean get() = controller.state.value.hasAudioTrack
    val muted: Boolean get() = controller.state.value.muted
    val preparingModel: Boolean get() = controller.state.value.preparingModel
    val audioNotice: String?
        get() = if (controller.state.value.audioInterrupted || controller.state.value.audioFailed) {
            controller.state.value.errorKey
        } else {
            null
        }
    val loading: Boolean get() = controller.state.value.loading
    val durationMs: Long get() = controller.state.value.durationMs
    val title: String get() = controller.state.value.title
    val isVideo: Boolean get() = controller.state.value.isVideo
    val strength: Float get() = controller.state.value.strength
    val swapped: Boolean get() = controller.state.value.swapped
    val previewPair: Boolean get() = controller.state.value.previewPair
    val hasMap: Boolean get() = controller.state.value.depthMode == AppDepthMode.MAP

    val depthMode: KernelDepthMode
        get() = KernelDepthMode.valueOf(controller.state.value.depthMode.name)

    val recent: ResumeEntry?
        get() = controller.state.value.resume?.let { entry ->
            ResumeEntry(
                uri = entry.uri,
                title = entry.title,
                video = entry.isVideo,
                durationMs = entry.durationMs,
                positionMs = entry.positionMs,
                strength = entry.strength,
                swapped = entry.swapped,
                previewPair = entry.previewPair,
                muted = entry.muted,
                depthMode = KernelDepthMode.valueOf(entry.depthMode),
                mapUri = entry.mapUri,
            )
        }

    fun open(uri: Uri, videoHint: Boolean? = null, displayName: String? = null) {
        controller.openMediaUri(uri.toString(), title = displayName, videoHint = videoHint)
    }

    fun openExternal(uri: Uri, persistableOffered: Boolean) {
        openHook?.invoke(uri, persistableOffered)
        controller.openMediaUri(uri.toString())
    }

    fun useSample(video: Boolean) {
        controller.openSample(if (video) SampleKind.MOTION else SampleKind.PHOTO)
    }

    /** 旧测试的 enterPlayback：新控制器打开视频即自动播放；这里补一次生命周期 resume。 */
    fun enterPlayback() = controller.resume()

    fun leavePlayback() = controller.pause()
    fun releasePlayback() = controller.release()
    fun togglePlay() = controller.togglePlay()
    fun seek(positionMs: Long) = controller.seek(positionMs)
    fun toggleMute() = controller.toggleMute()
    fun setDepthStrength(value: Float) = controller.setStrength(value)
    fun selectDepthMode(mode: KernelDepthMode) =
        controller.setDepthMode(AppDepthMode.valueOf(mode.name))
    fun swapEyes() = controller.toggleSwap()
    fun togglePreviewPair() = controller.togglePairPreview()

    fun openMap(uri: Uri, persistableOffered: Boolean = false) {
        openHook?.invoke(uri, persistableOffered)
        controller.openDepthMap(uri.toString())
    }

    fun resumeRecent() = controller.resumeLast()

    fun forgetRecent() {
        checkpointStore.clear()
        controller.dismissResumeCard()
        forgetHook?.invoke()
    }
}

/** 用真实 Android 端口装配迁移测试用控制器；可注入自定义音频工厂/检查点存储。 */
internal fun newLegacyViewer(
    context: Context,
    audioFactory: AudioPortFactory? = null,
    checkpointStore: CheckpointStore? = null,
): LegacyViewerFacade {
    val appContext = context.applicationContext
    val store = checkpointStore ?: PrefsCheckpointStore(appContext)
    val modelAvailable = try {
        appContext.assets.list("")?.contains("midas_small_256_fp16.tflite") == true
    } catch (_: Throwable) {
        false
    }
    val controller = OpenStereoController(
        scheduler = HandlerFrameScheduler(),
        clock = AndroidClock(),
        checkpoints = store,
        mediaSources = AndroidMediaSourceFactory(appContext),
        depthEngines = AndroidDepthEngineFactory(appContext),
        audioPorts = audioFactory ?: AndroidAudioPortFactory(appContext),
        sampleUriBuilder = { kind ->
            "android.resource://${appContext.packageName}/raw/${kind.rawName}"
        },
    )
    controller.attach()
    return LegacyViewerFacade(controller, store, modelAvailable)
}
