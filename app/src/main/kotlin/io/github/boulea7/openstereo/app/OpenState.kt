package io.github.boulea7.openstereo.app

import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.stereo.SourceLayout

/**
 * 控制器生命周期阶段（WP4 状态机）。
 *
 * 打开新源走 [OPENING]（loading=true）；新源首帧成功前旧源继续保留，
 * 打开失败置 [ERROR] 并带 [OpenState.errorKey]；媒体就绪后图片停在
 * [READY]，视频按播放/暂停在 [PLAYING]/[PAUSED] 间切换，自然结束为 [ENDED]。
 */
enum class Phase { OPENING, READY, PLAYING, PAUSED, ENDED, ERROR }

/**
 * 深度来源档位（控制器状态口径；与 vendored `depth.DepthMode` 枚举同名但
 * 属于 app 层，编解码用字符串，避免控制器依赖 Android 内核类型）。
 */
enum class DepthMode { QUICK, MODEL, MAP }

/** 内置样片种类；URI 由运行时用本包资源名构造 `android.resource://…/raw/<rawName>`。 */
enum class SampleKind(val rawName: String, val copyKey: String) {
    PHOTO("sample_photo", "samplePhotoName"),
    MOTION("sample_motion", "sampleMotionName"),
    SYNC("sample_sync", "sampleSyncName"),
}

/**
 * OpenStereo 单一控制器的不可变 UI 状态快照（WP4）。
 *
 * 控制器通过 `StateFlow<OpenState>` 暴露；Compose 层只观察状态与
 * [RenderedPair] 帧流，不直接接触 MediaPlayer / MediaCodec / LiteRT。
 * 所有用户可见错误/提示用 [errorKey]（蛇形键，对应 `OpenCopy` 键名）表达，
 * 由 UI 经 `OpenCopy` 翻译为中英文案。
 */
data class OpenState(
    val phase: Phase = Phase.READY,
    val title: String = "",
    /** 当前已接受媒体的 URI；打开中的新 URI 不覆盖此字段（旧源保留）。 */
    val uri: String? = null,
    val isVideo: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val playing: Boolean = false,
    val muted: Boolean = false,
    val strength: Float = 0.45f,
    val swapped: Boolean = false,
    val previewPair: Boolean = false,
    /** 「对比原图」临时态：true 时强度临时为 0，按钮文案为恢复立体。 */
    val comparing: Boolean = false,
    val depthMode: DepthMode = DepthMode.QUICK,
    val modelBackend: String? = null,
    val lastInferenceMs: Long? = null,
    /** 最近 30 个发布帧的有界滑动窗 fps。 */
    val fps: Float = 0f,
    val loading: Boolean = false,
    val preparingModel: Boolean = false,
    val errorKey: String? = null,
    val audioFailed: Boolean = false,
    val audioInterrupted: Boolean = false,
    /** 当前媒体是否有音轨（无音轨时 UI 不显示静音按钮、控制器不创建音频端口）。 */
    val hasAudioTrack: Boolean = false,
    /** 最近检查点 / 启动时加载的恢复条目（恢复卡数据源）。 */
    val resume: OpenResumeEntry? = null,
    val guideDismissed: Boolean = false,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
    val panelOpen: Boolean = false,
    val settingsOpen: Boolean = false,
    val playerWindowOpen: Boolean = false,
    /** 每发布一帧 SBS 合成图递增的代际号（UI 据此刷新图像）。 */
    val frameEpoch: Long = 0L,
    /** 发布对的整幅 SBS 尺寸（pairWidth = 2 × 单眼宽）。 */
    val pairWidth: Int = 0,
    val pairHeight: Int = 0,
    val inferenceP50Ms: Long? = null,
    val inferenceP95Ms: Long? = null,
    val depthFps: Float = 0f,
    val warpMs: Long = 0L,
    val standardSeparation: Float = 0.0055f,
    val conversionEnabled: Boolean = false,
    val convergence: Float = 0.5f,
    val temporalSmooth: Boolean = true,
    val detectedLayout: SourceLayout = SourceLayout.MONO,
    val layoutOverride: SourceLayout? = null,
) {
    val sourceLayout: SourceLayout get() = detectedLayout.withOverride(layoutOverride)
    val converting: Boolean get() = conversionEnabled && sourceLayout == SourceLayout.MONO
}

/**
 * 一帧已合成的左右并排像素（WP4 帧流载荷）。
 *
 * [pixels] 长度为 `2 * width * height`，按行存储：每行前 [width] 为左眼半幅、
 * 后 [width] 为右眼半幅（swap 语义已在 StereoConverter 内处理）。
 * 控制器不持有 Android Bitmap；UI 层（WP5）负责包装为 Bitmap / StereoImage。
 */
data class RenderedPair(
    val epoch: Long,
    val width: Int,
    val height: Int,
    val pixels: IntArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderedPair) return false
        return epoch == other.epoch && width == other.width && height == other.height &&
            pixels.contentEquals(other.pixels)
    }

    override fun hashCode(): Int {
        var result = epoch.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + pixels.contentHashCode()
        return result
    }
}
