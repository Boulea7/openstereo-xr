package io.github.boulea7.openstereo.app

import io.github.boulea7.openstereo.app.ports.AudioPortFactory
import io.github.boulea7.openstereo.app.ports.CheckpointStore
import io.github.boulea7.openstereo.app.ports.Clock
import io.github.boulea7.openstereo.app.ports.DepthEngineFactory
import io.github.boulea7.openstereo.app.ports.FramePixels
import io.github.boulea7.openstereo.app.ports.FrameScheduler
import io.github.boulea7.openstereo.app.ports.MediaFrameSource
import io.github.boulea7.openstereo.app.ports.MediaOpenResult
import io.github.boulea7.openstereo.app.ports.MediaSourceFactory
import io.github.boulea7.openstereo.core.InferenceWindow
import io.github.boulea7.openstereo.core.DepthThrottlePolicy
import io.github.boulea7.openstereo.core.LatestDepthCache
import io.github.boulea7.openstereo.core.PlaybackClock
import io.github.boulea7.openstereo.core.PlaybackPolicy
import io.github.boulea7.openstereo.core.StrengthPreset
import io.github.boulea7.openstereo.data.DepthModeKeys
import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.i18n.OpenI18n
import io.github.boulea7.openstereo.depth.DepthWorker
import io.github.boulea7.openstereo.app.ports.DepthResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong
import io.github.boulea7.openstereo.depth.TemporalDepth
import io.github.boulea7.openstereo.stereo.SourceLayout
import io.github.boulea7.openstereo.stereo.StereoConverter
import io.github.boulea7.openstereo.stereo.separationFraction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.max

/**
 * OpenStereo v0.1 单一控制器（WP4）。
 *
 * 由 stereo-viewer `ViewerController`（MIT 蓝本，见 THIRD_PARTY_NOTICES）
 * 产品化重写：状态机 / 代际丢弃 / 时钟锚点 / 检查点节流语义按蓝本重写，
 * 但控制器不依赖 Compose 与 Android View——所有框架能力经
 * [FrameScheduler] / [Clock] / [CheckpointStore] / 媒体·深度·音频端口注入，
 * 状态经 `StateFlow<OpenState>` 与 `StateFlow<RenderedPair?>` 暴露，
 * 因此全部关键路径可在纯 JVM 用假端口确定性测试。
 *
 * 线程模型：控制器的串行逻辑都投递到 [scheduler]；生产适配（WP5 接线）
 * 可把 scheduler 接到主线程 Handler（与 vendored MovieAudio 的主线程契约一致）
 * 或专用帧线程，端口实现自行负责解码/推理线程。
 */
class OpenStereoController(
    private val scheduler: FrameScheduler,
    private val clock: Clock,
    private val checkpoints: CheckpointStore,
    private val mediaSources: MediaSourceFactory,
    depthEngines: DepthEngineFactory,
    private val audioPorts: AudioPortFactory,
    val i18n: OpenI18n = OpenI18n(),
    private val sampleUriBuilder: (SampleKind) -> String = { kind ->
        "android.resource://io.github.boulea7.openstereo/raw/${kind.rawName}"
    },
    depthExecutor: ExecutorService? = null,
) {
    /** 当前双语文案表（语言跟随 [OpenI18n] 的系统/覆盖设置）。 */
    val copy: OpenCopy get() = i18n.copy

    private val playbackClock = PlaybackClock(clock::elapsedRealtime)
    private val throttle = DepthThrottlePolicy(clock::elapsedRealtime)
    private val depthCache = LatestDepthCache<FloatArray>()
    private val temporalDepth = TemporalDepth()
    private val inferenceWindow = InferenceWindow()

    private val _state = MutableStateFlow(OpenState())
    val state: StateFlow<OpenState> = _state.asStateFlow()

    private val _frames = MutableStateFlow<RenderedPair?>(null)
    /** 最新发布的 SBS 合成帧；UI 收集后包装为 Bitmap / StereoImage。 */
    val frames: StateFlow<RenderedPair?> = _frames.asStateFlow()

    // ---- 代际与工作状态 ----
    @Volatile private var sourceVersion = 0
    @Volatile private var mapVersion = 0
    private val depthGeneration = AtomicLong()
    private var renderedGeneration = -1L
    private data class DepthRequest(val generation: Long, val result: Future<DepthResult>)
    private var pendingDepth: DepthRequest? = null
    private var lastCheckpointElapsed = 0L
    private var strengthPreset: String? = null
    /** 「对比原图」临时保存的原强度；非 null 表示当前处于对比（强度临时 0）。 */
    private var comparisonStrength: Float? = null

    private var activeSource: MediaFrameSource? = null
    private val depthWorker = DepthWorker(depthEngines, depthExecutor)
    private var audio: io.github.boulea7.openstereo.app.ports.AudioPort? = null
    private var audioActive = false
    private var resumePlaybackVersion: Int? = null

    private var mapUri: String? = null
    /** 当前源单眼帧尺寸（深度图宽高比校验用）。 */
    private var currentEyeWidth = 0
    private var currentEyeHeight = 0
    /** 图片源首帧像素缓存：调强度/眼序只重合成，不重新解码。 */
    private var cachedImagePixels: FramePixels? = null
    private var imageDepthCache: FloatArray? = null
    private var mapDepthCache: Pair<String, IntArray>? = null

    private val deliveryTimes = ArrayDeque<Long>()
    private var released = false

    /** 渲染循环自调度句柄（removeCallbacks 需要同一实例）。 */
    private val renderTick: () -> Unit = { renderFrame(exact = false) }

    // ================= 生命周期 =================

    /** Activity/Application 附着：加载最近检查点作为恢复卡数据。 */
    fun attach() {
        if (released) return
        val entry = checkpoints.load() ?: return
        _state.value = _state.value.copy(
            resume = entry,
            guideDismissed = entry.guideDismissed,
            highContrast = entry.highContrast,
            reduceMotion = entry.reduceMotion,
        )
    }

    /** Activity onResume：若此前在播放则重启渲染循环与音频。 */
    fun resume() {
        if (released) return
        val s = _state.value
        val resumeInterruptedPlayback = resumePlaybackVersion == sourceVersion
        resumePlaybackVersion = null
        if (resumeInterruptedPlayback && s.phase == Phase.PAUSED) {
            togglePlay()
        } else if (s.playing && activeSource != null) {
            if (!audioActive) ensureAudioStarted(currentPosition())
            scheduler.removeCallbacks(renderTick)
            scheduler.post(renderTick)
        }
    }

    /** Activity onPause / 后台：强制检查点并暂停播放（画面与声音冻结）。 */
    fun pause() {
        if (released) return
        val s = _state.value
        if (s.isVideo && s.playing) {
            resumePlaybackVersion = sourceVersion
            resetVideoDepth()
            // 先取时钟位置并落状态，再写强制检查点，保证书签位置与冻结帧一致。
            val pos = currentPosition()
            playbackClock.reset(pos, clock.elapsedRealtime())
            _state.value = s.copy(positionMs = pos)
            forceCheckpoint()
            audioActive = false
            audio?.pause()
            scheduler.removeCallbacks(renderTick)
            _state.value = _state.value.copy(playing = false, phase = Phase.PAUSED)
        } else {
            forceCheckpoint()
        }
    }

    fun detach() {
        // 进程级控制器随 Application 存活；Activity 销毁不释放端口。
    }

    /** 彻底释放（测试 / 进程退出）：检查点 + 全部端口 + 调度器。 */
    fun release() {
        if (released) return
        released = true
        runCatching { forceCheckpoint() }
        scheduler.removeCallbacks(renderTick)
        scheduler.shutdown()
        runCatching { audio?.release() }
        audio = null
        audioActive = false
        depthWorker.close()
        runCatching { activeSource?.close() }
        activeSource = null
        cachedImagePixels = null
        _frames.value = null
    }

    // ================= 打开媒体 =================

    /** 打开三个内置原创/公共领域样片之一（URI 为 android.resource）。 */
    fun openSample(kind: SampleKind) {
        val name = when (kind) {
            SampleKind.PHOTO -> copy.samplePhotoName
            SampleKind.MOTION -> copy.sampleMotionName
            SampleKind.SYNC -> copy.sampleSyncName
        }
        openMediaUri(sampleUriBuilder(kind), title = name, videoHint = kind != SampleKind.PHOTO)
    }

    /**
     * 打开 content / android.resource URI。
     * 代际号丢弃过期打开；新源首帧成功前保留旧源；失败置 ERROR + errorKey。
     */
    fun openMediaUri(
        uri: String,
        title: String? = null,
        videoHint: Boolean? = null,
        saved: OpenResumeEntry? = null,
    ) {
        if (released) return
        val version = ++sourceVersion
        scheduler.removeCallbacks(renderTick)
        forceCheckpoint()
        closeAudio()
        _state.value = _state.value.copy(
            phase = Phase.OPENING,
            loading = true,
            errorKey = null,
        )
        val source = mediaSources.create()
        source.open(uri, videoHint) { result ->
            scheduler.post {
                if (released || version != sourceVersion) {
                    runCatching { source.close() }
                    return@post
                }
                when (result) {
                    is MediaOpenResult.Opened -> acceptOpen(source, result, uri, title, saved)
                    is MediaOpenResult.Failed -> {
                        runCatching { source.close() }
                        onOpenFailed(result.errorKey)
                    }
                }
            }
        }
    }

    /**
     * Activity SAF / VIEW / SEND 外部入口（WP5 picker / WP6 intent）。
     * [media]=true 打开为照片或视频（videoHint=null，解码器按实际字节判定）；
     * [media]=false 打开为外部灰度深度图。持久 URI 授权由 Activity / CheckpointStore 处理。
     */
    fun openExternal(uri: String, media: Boolean = true) {
        if (released) return
        if (!media) {
            openDepthMap(uri)
            return
        }
        openMediaUri(uri, videoHint = null)
    }

    /** SAF 选择器无法拉起（宿主未就绪 / 系统拒绝）时置可读错误态，不崩溃。 */
    fun reportPickerLaunchFailed() {
        if (released) return
        _state.value = _state.value.copy(
            phase = Phase.ERROR,
            loading = false,
            errorKey = ERR_MEDIA_UNREADABLE,
        )
    }

    /** 「继续上次 / 重新打开」：先做授权校验，失效置 uri_expired。 */
    fun resumeLast() {
        val entry = _state.value.resume ?: checkpoints.load() ?: return
        if (!checkpoints.isUriAccessible(entry.uri)) {
            _state.value = _state.value.copy(phase = Phase.ERROR, errorKey = ERR_URI_EXPIRED)
            return
        }
        openMediaUri(
            uri = entry.uri,
            title = entry.title.takeIf { it.isNotBlank() },
            videoHint = entry.isVideo,
            saved = entry,
        )
    }

    /** 关闭恢复卡（仅本会话隐藏；记录仍在存储中）。 */
    fun dismissResumeCard() {
        _state.value = _state.value.copy(resume = null)
    }

    private fun acceptOpen(
        source: MediaFrameSource,
        opened: MediaOpenResult.Opened,
        uri: String,
        titleOverride: String?,
        saved: OpenResumeEntry?,
    ) {
        // 新源首帧已成功：此刻才替换并关闭旧源。
        activeSource?.close()
        activeSource = source

        resetVideoDepth()
        imageDepthCache = null
        mapDepthCache = null
        val profile = saved ?: checkpoints.loadProfile(uri)
        mapUri = profile?.mapUri?.takeUnless { opened.isVideo }
        comparisonStrength = null
        cachedImagePixels = if (!opened.isVideo) opened.firstFrame else null
        currentEyeWidth = opened.firstFrame.width
        currentEyeHeight = opened.firstFrame.height

        val startPosition = (saved?.positionMs ?: 0L).coerceIn(0L, opened.durationMs)
        playbackClock.durationMs = opened.durationMs
        playbackClock.reset(startPosition, clock.elapsedRealtime())
        deliveryTimes.clear()

        val current = _state.value
        val restored = saved != null
        val restoredStrength = profile?.strength?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
        strengthPreset = profile?.strengthPreset

        _state.value = OpenState(
            phase = if (opened.isVideo && !restored) Phase.PLAYING else Phase.READY,
            title = titleOverride?.takeIf { it.isNotBlank() } ?: opened.title,
            uri = uri,
            isVideo = opened.isVideo,
            durationMs = opened.durationMs,
            positionMs = startPosition,
            playing = opened.isVideo && !restored,
            muted = saved?.muted ?: current.muted,
            strength = restoredStrength ?: OpenResumeEntry.DEFAULT_STRENGTH,
            swapped = profile?.swapped ?: false,
            previewPair = saved?.previewPair ?: current.previewPair,
            conversionEnabled = profile?.conversionEnabled ?: false,
            convergence = profile?.convergence ?: 0.5f,
            temporalSmooth = profile?.temporalSmooth ?: true,
            detectedLayout = SourceLayout.detect(opened.title, opened.layoutHint),
            layoutOverride = profile?.layoutOverride,
            depthMode = when (profile?.depthMode) {
                null, DepthModeKeys.MODEL -> DepthMode.MODEL
                DepthModeKeys.MAP -> if (mapUri != null) DepthMode.MAP else DepthMode.QUICK
                else -> DepthMode.QUICK
            },
            hasAudioTrack = opened.hasAudioTrack,
            resume = saved ?: current.resume,
            guideDismissed = saved?.guideDismissed ?: current.guideDismissed,
            highContrast = saved?.highContrast ?: current.highContrast,
            reduceMotion = saved?.reduceMotion ?: current.reduceMotion,
            panelOpen = current.panelOpen,
            settingsOpen = current.settingsOpen,
            playerWindowOpen = current.playerWindowOpen,
            frameEpoch = current.frameEpoch,
            pairWidth = current.pairWidth,
            pairHeight = current.pairHeight,
        )

        openAudio(uri, opened.hasAudioTrack, _state.value.muted)

        // 首帧立即合成发布（图片即最终帧；视频为第 0 帧）。
        composeAndPublish(opened.firstFrame, startPosition)

        checkpoint(force = true)

        if (_state.value.playing) {
            scheduleRenderLoop()
        } else if (opened.isVideo && startPosition > 0L) {
            // 恢复到保存位置：出一张精确帧。
            scheduler.post { renderFrame(exact = true) }
        }
    }

    private fun onOpenFailed(errorKey: String) {
        _state.value = _state.value.copy(
            phase = Phase.ERROR,
            loading = false,
            errorKey = errorKey.ifBlank { ERR_MEDIA_UNREADABLE },
        )
    }

    // ================= 播放控制 =================

    fun togglePlay() {
        val s = _state.value
        if (activeSource == null || !s.isVideo) return
        resumePlaybackVersion = null

        if (s.playing) {
            val pos = currentPosition()
            audioActive = false
            audio?.pause()
            scheduler.removeCallbacks(renderTick)
            playbackClock.reset(pos, clock.elapsedRealtime())
            _state.value = s.copy(playing = false, phase = Phase.PAUSED, positionMs = pos)
            resetVideoDepth()
            forceCheckpoint()
            val version = sourceVersion
            scheduler.post {
                if (version == sourceVersion && !_state.value.playing) renderFrame(exact = true)
            }
            return
        }

        // ENDED 重播或位置在结尾：归零。
        val from = if (s.phase == Phase.ENDED || s.positionMs >= s.durationMs) 0L else s.positionMs
        if (from == 0L) resetVideoDepth()
        playbackClock.reset(from, clock.elapsedRealtime())
        audio?.seekTo(from)
        _state.value = s.copy(
            playing = true,
            phase = Phase.PLAYING,
            positionMs = from,
            audioInterrupted = false,
            errorKey = if (s.audioFailed) ERR_AUDIO_FAILED else null,
        )
        forceCheckpoint()
        ensureAudioStarted(from)
        scheduler.removeCallbacks(renderTick)
        scheduler.post(renderTick)
    }

    fun seek(positionMs: Long) {
        val s = _state.value
        if (activeSource == null || !s.isVideo) return
        val target = PlaybackPolicy.clampSeek(positionMs, s.durationMs)

        audioActive = false
        audio?.pause()
        audio?.seekTo(target)
        playbackClock.reset(target, clock.elapsedRealtime())
        resetVideoDepth()
        scheduler.removeCallbacks(renderTick)

        _state.value = s.copy(
            positionMs = target,
            phase = if (s.playing) Phase.PLAYING else Phase.PAUSED,
            errorKey = null,
            audioInterrupted = false,
        )
        forceCheckpoint()
        scheduler.post { renderFrame(exact = true) }
        if (s.playing) scheduleRenderLoop()
    }

    fun toggleMute() {
        val s = _state.value
        if (!s.hasAudioTrack) return
        val newMuted = !s.muted
        _state.value = s.copy(muted = newMuted)
        audio?.setMuted(newMuted)
        forceCheckpoint()
        // 焦点中断后用户「静音继续」：静音同时恢复播放。
        if (newMuted && s.audioInterrupted && !s.playing) togglePlay()
    }

    /** 音频媒体时钟位置（ms）；音频未活跃 / 无端口时返回 null（测试与 UI 回执用）。 */
    fun audioPositionMs(): Long? = if (audioActive) audio?.positionMs() else null

    // ================= 深度 / 眼序 / 对照 =================

    fun setStrength(value: Float) {
        if (!value.isFinite()) return
        // 滑块 / 键盘的真实强度输入会退出「对比原图」临时态并丢弃保存值。
        comparisonStrength = null
        _state.value = _state.value.copy(strength = value.coerceIn(0f, 1f), comparing = false)
        strengthPreset = null
        checkpoint(force = false)
        requestRecompose()
    }

    /** 强度滑块松手 / 键盘步长提交：立即写检查点（拖拽中只走节流写）。 */
    fun commitStrengthAdjustment() {
        forceCheckpoint()
    }

    fun setPreset(preset: StrengthPreset) {
        strengthPreset = preset.name
        comparisonStrength = null
        _state.value = _state.value.copy(strength = preset.strength, comparing = false)
        forceCheckpoint()
        requestRecompose()
    }

    /** 对比原图：首次保存当前强度并临时归零；再次调用恢复。 */
    fun toggleCompare() {
        val current = _state.value
        if (comparisonStrength == null) {
            comparisonStrength = current.strength
            strengthPreset = null
            _state.value = current.copy(strength = 0f, comparing = true)
            checkpoint(force = false)
            requestRecompose()
        } else {
            val restore = comparisonStrength ?: StrengthPreset.STANDARD.strength
            comparisonStrength = null
            _state.value = _state.value.copy(strength = restore, comparing = false)
            forceCheckpoint()
            requestRecompose()
        }
    }

    fun toggleSwap() {
        _state.value = _state.value.copy(swapped = !_state.value.swapped)
        forceCheckpoint()
        requestRecompose()
    }

    fun togglePairPreview() {
        _state.value = _state.value.copy(previewPair = !_state.value.previewPair)
        forceCheckpoint()
    }

    private fun resetVideoDepth() {
        depthGeneration.incrementAndGet()
    }

    private fun clearFrameHistory() {
        throttle.reset()
        depthCache.clear()
        temporalDepth.reset()
        inferenceWindow.clear()
    }

    fun setConversionEnabled(enabled: Boolean) = editCurrentMedia {
        val s = _state.value
        if (s.sourceLayout != SourceLayout.MONO || s.conversionEnabled == enabled) return@editCurrentMedia
        _state.value = s.copy(
            conversionEnabled = enabled,
            preparingModel = false, modelBackend = null, lastInferenceMs = null, errorKey = null,
        )
        imageDepthCache = null
        resetVideoDepth()
        forceCheckpoint()
        requestRecompose()
    }

    fun setLayoutOverride(layout: SourceLayout?) = editCurrentMedia {
        val s = _state.value
        if (layout == SourceLayout.MONO && s.detectedLayout != SourceLayout.MONO) return@editCurrentMedia
        imageDepthCache = null
        _state.value = s.copy(layoutOverride = layout, modelBackend = null, lastInferenceMs = null, errorKey = null)
        resetVideoDepth()
        forceCheckpoint()
        requestRecompose()
    }

    fun setConvergence(value: Float) = editCurrentMedia {
        if (!value.isFinite() || !_state.value.converting) return@editCurrentMedia
        _state.value = _state.value.copy(convergence = value.coerceIn(0f, 1f))
        checkpoint(force = false)
        requestRecompose()
    }

    fun commitConvergence() = editCurrentMedia { forceCheckpoint() }

    fun setTemporalSmooth(enabled: Boolean) = editCurrentMedia {
        _state.value = _state.value.copy(temporalSmooth = enabled)
        resetVideoDepth()
        forceCheckpoint()
        requestRecompose()
    }

    private fun editCurrentMedia(action: () -> Unit) {
        val version = sourceVersion
        scheduler.post {
            if (!released && version == sourceVersion && activeSource != null && !_state.value.loading) action()
        }
    }

    fun setDepthMode(mode: DepthMode) {
        val s = _state.value
        if (s.sourceLayout != SourceLayout.MONO || (mode == DepthMode.MAP && mapUri == null)) return
        if (mode == s.depthMode && s.conversionEnabled) {
            requestRecompose()
            return
        }
        imageDepthCache = null
        _state.value = s.copy(
            conversionEnabled = true,
            standardSeparation = 0.0055f,
            modelBackend = null,
            lastInferenceMs = null,
            depthMode = mode,
            preparingModel = mode == DepthMode.MODEL && s.strength > 0f,
            errorKey = null,
        )
        resetVideoDepth()
        forceCheckpoint()
        requestRecompose()
    }

    /**
     * 打开外部灰度深度图（仅图片）。先用独立探针源读尺寸做宽高比 ±2% 校验，
     * 不匹配置 map_aspect；通过后记录 mapUri 并切到 MAP 档（像素由深度引擎加载）。
     */
    fun openDepthMap(uri: String) {
        val s = _state.value
        if (activeSource == null || s.isVideo || s.loading || s.sourceLayout != SourceLayout.MONO) return
        val requestMap = ++mapVersion
        val sourceVersionNow = sourceVersion
        val photoWidth = currentEyeWidth
        val photoHeight = currentEyeHeight

        val probe = mediaSources.create()
        probe.open(uri, videoHint = false) { result ->
            scheduler.post {
                if (requestMap != mapVersion || sourceVersionNow != sourceVersion || _state.value.sourceLayout != SourceLayout.MONO) {
                    runCatching { probe.close() }
                    return@post
                }
                when (result) {
                    is MediaOpenResult.Failed -> {
                        runCatching { probe.close() }
                        _state.value = _state.value.copy(errorKey = ERR_MAP_ASPECT)
                    }
                    is MediaOpenResult.Opened -> {
                        val mapAspect = result.firstFrame.width.toDouble() /
                            result.firstFrame.height.coerceAtLeast(1)
                        val photoAspect = photoWidth.toDouble() / photoHeight.coerceAtLeast(1)
                        runCatching { probe.close() }
                        if (abs(1.0 - mapAspect / photoAspect) > MAP_ASPECT_TOLERANCE) {
                            _state.value = _state.value.copy(errorKey = ERR_MAP_ASPECT)
                            return@post
                        }
                        mapUri = uri
                        mapDepthCache = null
                        _state.value = _state.value.copy(depthMode = DepthMode.MAP, conversionEnabled = true, errorKey = null)
                        forceCheckpoint()
                        requestRecompose()
                    }
                }
            }
        }
    }

    fun removeDepthMap() {
        mapVersion++
        mapUri = null
        mapDepthCache = null
        if (_state.value.depthMode == DepthMode.MAP) {
            _state.value = _state.value.copy(depthMode = DepthMode.QUICK)
        }
        forceCheckpoint()
        requestRecompose()
    }

    // ================= 面板 / 窗口 / 无障碍 =================

    fun setPanelOpen(open: Boolean) {
        _state.value = _state.value.copy(panelOpen = open)
    }

    fun setSettingsOpen(open: Boolean) {
        _state.value = _state.value.copy(settingsOpen = open)
    }

    /** 请求打开 W2 播放窗口（实际 WindowContainer 由 UI/导航层挂载）。 */
    fun requestOpenPlayer() {
        _state.value = _state.value.copy(playerWindowOpen = true)
    }

    /** UI 导航层在 W2 容器实际打开 / 关闭后回写可见性。 */
    fun setPlayerWindowVisible(visible: Boolean) {
        _state.value = _state.value.copy(playerWindowOpen = visible)
    }

    fun setGuideDismissed(dismissed: Boolean) {
        _state.value = _state.value.copy(guideDismissed = dismissed)
        forceCheckpoint()
    }

    fun setHighContrast(on: Boolean) {
        _state.value = _state.value.copy(highContrast = on)
        forceCheckpoint()
    }

    fun setReduceMotion(on: Boolean) {
        _state.value = _state.value.copy(reduceMotion = on)
        forceCheckpoint()
    }

    /**
     * 返回 / Esc 优先级：调整面板开 → 关面板并消费；否则设置子窗；
     * 都没有 → 返回 false（交给系统退后台，Activity onPause 落检查点）。
     */
    fun handleBack(): Boolean {
        val s = _state.value
        return when {
            s.panelOpen -> {
                _state.value = s.copy(panelOpen = false)
                true
            }
            s.settingsOpen -> {
                _state.value = s.copy(settingsOpen = false)
                true
            }
            else -> false
        }
    }

    // ================= 检查点 =================

    /**
     * 写检查点。[force]=true（暂停/seek/换源/生命周期）立即写；
     * 播放循环中的周期调用受 5s 节流。
     */
    fun checkpoint(force: Boolean = false) {
        val s = _state.value
        val uri = s.uri ?: return
        val now = clock.elapsedRealtime()
        if (!force && now - lastCheckpointElapsed < CHECKPOINT_INTERVAL_MS) return
        // A one-time share is playable for this session, but cannot be reopened as a bookmark.
        if (!checkpoints.isUriAccessible(uri)) return

        val entry = OpenResumeEntry(
            uri = uri,
            title = s.title,
            isVideo = s.isVideo,
            durationMs = s.durationMs,
            positionMs = s.positionMs.coerceIn(0L, s.durationMs),
            strength = comparisonStrength ?: s.strength,
            conversionEnabled = s.conversionEnabled,
            convergence = s.convergence,
            temporalSmooth = s.temporalSmooth,
            layoutOverride = s.layoutOverride,
            swapped = s.swapped,
            previewPair = s.previewPair,
            muted = s.muted,
            depthMode = s.depthMode.name,
            mapUri = if (s.depthMode == DepthMode.MAP) mapUri else null,
            strengthPreset = strengthPreset,
            highContrast = s.highContrast,
            reduceMotion = s.reduceMotion,
            guideDismissed = s.guideDismissed,
        )
        checkpoints.save(entry)
        lastCheckpointElapsed = now
        _state.value = s.copy(resume = entry)
    }

    private fun forceCheckpoint() = checkpoint(force = true)

    // ================= 渲染循环 =================

    private fun scheduleRenderLoop() {
        scheduler.removeCallbacks(renderTick)
        scheduler.postDelayed(FRAME_INTERVAL_MS, renderTick)
    }

    private fun currentPosition(): Long {
        val s = _state.value
        playbackClock.durationMs = s.durationMs
        val audioPos = if (audioActive) audio?.positionMs() else null
        return playbackClock.positionMs(audioPos, audioActive)
    }

    private fun renderFrame(exact: Boolean) {
        if (released) return
        val s = _state.value
        val source = activeSource ?: return
        val time = if (s.isVideo && !s.playing) s.positionMs else currentPosition()
        val frame = try {
            source.renderAt(time, exact)
        } catch (_: Throwable) {
            onFrameError(s.depthMode)
            return
        } ?: return

        composeAndPublish(frame, time)

        if (s.isVideo) {
            if (s.durationMs > 0L && time >= s.durationMs) {
                handleNaturalEnd(time)
            } else if (s.playing && !exact) {
                scheduleRenderLoop()
            }
        }
    }

    /** 图片调参后复用缓存源帧重合成，不触碰媒体源。 */
    private fun requestRecompose() {
        if (activeSource == null) return
        val s = _state.value
        if (!s.isVideo && cachedImagePixels != null) {
            scheduler.post {
                cachedImagePixels?.let { composeAndPublish(it, _state.value.positionMs) }
            }
        } else {
            scheduler.post { renderFrame(exact = true) }
        }
    }

    private fun composeAndPublish(frame: FramePixels, timeMs: Long) {
        val s = _state.value
        val w = frame.width
        val h = frame.height
        currentEyeWidth = w
        currentEyeHeight = h

        val generation = depthGeneration.get()
        if (generation != renderedGeneration) {
            clearFrameHistory()
            renderedGeneration = generation
        }
        var warpMs = 0L
        val pair = if (s.converting && s.strength > 0f) {
            val depth = obtainDepth(frame, s)
            if (depth == null && _state.value.depthMode == DepthMode.MODEL) {
                // During warm-up and after a cut, show the source until this scene has a depth map.
                SourceLayout.MONO.unpack(frame, false)
            } else {
                val calibrated = separationFraction(s.strength, _state.value.standardSeparation) / 0.02f
                val start = clock.elapsedRealtime()
                FramePixels(w * 2, h, StereoConverter.convert(
                    frame.pixels, w, h, calibrated, s.swapped, depth, s.convergence,
                )).also { warpMs = clock.elapsedRealtime() - start }
            }
        } else {
            s.sourceLayout.unpack(frame, s.swapped)
        }
        val effective = _state.value
        val epoch = effective.frameEpoch + 1
        _frames.value = RenderedPair(epoch, pair.width / 2, pair.height, pair.pixels)

        recordDelivery(clock.elapsedRealtime())
        _state.value = _state.value.copy(
            frameEpoch = epoch,
            warpMs = warpMs,
            pairWidth = pair.width,
            pairHeight = pair.height,
            positionMs = timeMs.coerceIn(0L, effective.durationMs),
            preparingModel = _state.value.converting && _state.value.depthMode == DepthMode.MODEL &&
                _state.value.strength > 0f && _state.value.modelBackend == null,
        )
        if (s.isVideo) checkpoint(force = false)
    }

    /**
     * 取得与帧同尺寸的 FloatArray 深度（0 远 1 近）；QUICK 返回 null
     * （StereoConverter 内建色彩/纹理先验）。MODEL 视频走 120ms 节流 + 单槽复用。
     */
    private fun obtainDepth(frame: FramePixels, s: OpenState): FloatArray? {
        if (s.strength <= 0f) return null
        return when (s.depthMode) {
            DepthMode.QUICK -> null
            DepthMode.MAP -> {
                val uri = mapUri ?: return null
                val cached = mapDepthCache?.takeIf { it.first == uri }?.second
                val ints = cached ?: run {
                    val result = try {
                        depthWorker.submit(frame, DepthMode.MAP, uri).get()
                    } catch (_: Throwable) {
                        fallbackToQuick(ERR_MAP_ASPECT)
                        return null
                    }
                    val depth = result.depth?.takeIf { result.fallbackKey == null } ?: run {
                        fallbackToQuick(ERR_MAP_ASPECT)
                        return null
                    }
                    mapDepthCache = uri to depth
                    depth
                }
                toDepthFloats(ints, frame.width * frame.height)
            }
            DepthMode.MODEL -> modelDepth(frame, s)
        }
    }

    private fun modelDepth(frame: FramePixels, s: OpenState): FloatArray? {
        if (!s.isVideo) {
            imageDepthCache?.let { return it }
            val result = depthWorker.submit(frame, DepthMode.MODEL)
            return acceptModel(result, frame, smooth = false)?.also { imageDepthCache = it }
        }

        val sizeKey = "${frame.width}x${frame.height}"
        if (temporalDepth.beginsScene(frame)) {
            renderedGeneration = depthGeneration.incrementAndGet()
            depthCache.clear()
            throttle.reset()
        }
        val generation = renderedGeneration
        val wait = !s.playing
        val pending = pendingDepth
        if (pending != null) {
            if (!pending.result.isDone && !wait) return depthCache.get()
            pendingDepth = null
            if (pending.generation == generation) {
                val depth = acceptModel(pending.result, frame, s.temporalSmooth) ?: return null
                depthCache.put(depth)
            } else if (wait) {
                // A paused seek needs an exact map. Drain the obsolete job before submitting its replacement.
                runCatching { pending.result.get() }
            }
        }
        if (throttle.shouldRequest(sizeKey, generation)) {
            throttle.markRequested(sizeKey, generation)
            val result = depthWorker.submit(frame, DepthMode.MODEL)
            if (wait || result.isDone) {
                val depth = acceptModel(result, frame, s.temporalSmooth) ?: return null
                depthCache.put(depth)
            } else {
                pendingDepth = DepthRequest(generation, result)
            }
        }
        return depthCache.get()
    }

    private fun acceptModel(result: Future<DepthResult>, frame: FramePixels, smooth: Boolean): FloatArray? {
        val measured = try {
            result.get()
        } catch (_: java.util.concurrent.ExecutionException) {
            null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        }
        val ints = measured?.depth
        if (ints == null || ints.size != frame.pixels.size || measured.fallbackKey != null) {
            fallbackToQuick(ERR_MODEL_UNAVAILABLE)
            return null
        }
        val depth = toDepthFloats(ints, ints.size)
        val stats = inferenceWindow.add(clock.elapsedRealtime(), measured.elapsedMs)
        _state.value = _state.value.copy(
            inferenceP50Ms = stats.p50Ms, inferenceP95Ms = stats.p95Ms, depthFps = stats.depthFps,
            standardSeparation = measured.standardSeparation,
            modelBackend = measured.backend,
            lastInferenceMs = measured.elapsedMs,
            preparingModel = false,
        )
        return if (smooth) temporalDepth.smooth(depth) else depth
    }

    private fun toDepthFloats(ints: IntArray, size: Int): FloatArray =
        FloatArray(size) { index ->
            if (index < ints.size) (ints[index] and 0xFF) / 255f else 0.5f
        }

    private fun fallbackToQuick(errorKey: String) {
        resetVideoDepth()
        imageDepthCache = null
        _state.value = _state.value.copy(
            standardSeparation = 0.0055f,
            modelBackend = null,
            lastInferenceMs = null,
            depthMode = DepthMode.QUICK,
            preparingModel = false,
            errorKey = errorKey,
        )
    }

    /**
     * WP7 [io.github.boulea7.openstereo.depth.DepthEngineRouter] 的受控回退通知：
     * 路由已用 QUICK 先验产出本帧，这里把模式切回 QUICK 并挂错误键
     * （model_unavailable / map_aspect），UI 分段禁用模型档并显示原因。
     */
    fun handleDepthFallback(errorKey: String) {
        if (released) return
        fallbackToQuick(errorKey)
    }

    private fun recordDelivery(now: Long) {
        deliveryTimes.addLast(now)
        while (deliveryTimes.size > FPS_WINDOW) deliveryTimes.removeFirst()
        val fps = if (deliveryTimes.size >= 2) {
            val span = deliveryTimes.last() - deliveryTimes.first()
            if (span > 0L) (deliveryTimes.size - 1) * 1_000f / span else 0f
        } else {
            0f
        }
        _state.value = _state.value.copy(fps = fps)
    }

    private fun onFrameError(mode: DepthMode) {
        val key = if (mode == DepthMode.MODEL) ERR_MODEL_UNAVAILABLE else ERR_MEDIA_UNREADABLE
        runCatching { audio?.pause() }
        _state.value = _state.value.copy(playing = false, phase = Phase.ERROR, errorKey = key)
    }

    // ================= 音频三路径 =================

    private fun openAudio(uri: String, hasAudio: Boolean, muted: Boolean) {
        if (!hasAudio) return
        closeAudio()
        val port = audioPorts.create()
        audio = port
        port.onInterrupted = { time -> scheduler.post { handleAudioInterrupted(time) } }
        port.onEnded = { time -> scheduler.post { handleAudioEnded(time) } }
        port.setMuted(muted)
        port.prepare(uri) { available ->
            scheduler.post {
                if (audio !== port) return@post
                if (!available) {
                    _state.value = _state.value.copy(audioFailed = true, errorKey = ERR_AUDIO_FAILED)
                    audioActive = false
                    runCatching { port.release() }
                    if (audio === port) audio = null
                    return@post
                }
                if (_state.value.playing) ensureAudioStarted(_state.value.positionMs)
            }
        }
    }

    private fun ensureAudioStarted(atMs: Long) {
        val port = audio ?: return
        if (_state.value.audioFailed) return
        val ok = try {
            port.play(atMs)
        } catch (_: Throwable) {
            false
        }
        if (ok) {
            audioActive = true
        } else {
            handleAudioInterrupted(atMs)
        }
    }

    private fun closeAudio() {
        audioActive = false
        val previous = audio
        audio = null
        runCatching { previous?.release() }
    }

    /** 路径①：音频焦点 transient 丢失 / 启动被拒 → 暂停 + interrupted 提示。 */
    private fun handleAudioInterrupted(time: Long) {
        val s = _state.value
        audioActive = false
        runCatching { audio?.pause() }
        val at = time.coerceIn(0L, s.durationMs)
        playbackClock.reset(at, clock.elapsedRealtime())
        _state.value = s.copy(
            playing = false,
            phase = Phase.PAUSED,
            positionMs = at,
            audioInterrupted = true,
            errorKey = ERR_AUDIO_INTERRUPTED,
        )
        forceCheckpoint()
        scheduler.post { renderFrame(exact = true) }
    }

    /** 路径③：自然结束 → ENDED 停在末帧；再按播放归零重播。 */
    private fun handleAudioEnded(time: Long) {
        val s = _state.value
        audioActive = false
        val end = maxOf(s.positionMs, time).coerceIn(0L, s.durationMs)
        val at = if (s.durationMs - end <= END_TOLERANCE_MS) s.durationMs else end
        playbackClock.reset(at, clock.elapsedRealtime())
        _state.value = s.copy(playing = false, phase = Phase.ENDED, positionMs = at)
    }

    /** 渲染循环按媒体时钟检测到结尾（纯时钟路径或音频回调缺失时的兜底）。 */
    private fun handleNaturalEnd(time: Long) {
        val s = _state.value
        if (s.phase == Phase.ENDED) return
        audioActive = false
        runCatching { audio?.pause() }
        val at = s.durationMs.coerceAtLeast(0L)
        playbackClock.reset(at, clock.elapsedRealtime())
        _state.value = s.copy(playing = false, phase = Phase.ENDED, positionMs = at.coerceAtLeast(time))
        forceCheckpoint()
    }

    companion object {
        const val ERR_MEDIA_UNREADABLE = "media_unreadable"
        const val ERR_FRAME_LIMIT = "frame_limit"
        const val ERR_URI_EXPIRED = "uri_expired"
        const val ERR_MODEL_UNAVAILABLE = "model_unavailable"
        const val ERR_MAP_ASPECT = "map_aspect"
        const val ERR_AUDIO_FAILED = "audio_failed"
        const val ERR_AUDIO_INTERRUPTED = "audio_interrupted"

        private const val FRAME_INTERVAL_MS = 42L
        private const val CHECKPOINT_INTERVAL_MS = 5_000L
        private const val FPS_WINDOW = 30
        private const val MAP_ASPECT_TOLERANCE = 0.02
        private const val END_TOLERANCE_MS = 120L
    }
}
