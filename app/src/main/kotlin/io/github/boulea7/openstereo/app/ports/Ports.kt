package io.github.boulea7.openstereo.app.ports

import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.data.OpenResumeEntry

/**
 * 时间端口：控制器只依赖这两个读数，生产实现包 `SystemClock`，
 * JVM 测试用手动时钟注入。
 */
interface Clock {
    /** 单调递增的 elapsedRealtime（ms），用于播放锚点与节流。 */
    fun elapsedRealtime(): Long

    /** 墙钟毫秒（System.currentTimeMillis），用于检查点时间戳等。 */
    fun nowMillis(): Long
}

/**
 * 串行调度端口：控制器的打开回调与渲染循环都投递到这里。
 * 生产实现用 Handler（主线程或专用工作线程），测试用 [ManualScheduler]。
 */
interface FrameScheduler {
    fun post(action: () -> Unit)
    fun postDelayed(delayMs: Long, action: () -> Unit)
    /** 移除指定的同一 action 实例（渲染循环自调度句柄）。 */
    fun removeCallbacks(action: () -> Unit)
    fun shutdown()
}

/** 检查点持久化端口（WP4 只要求 load/save；授权校验为可选缝）。 */
interface CheckpointStore {
    fun load(): OpenResumeEntry?
    fun loadProfile(uri: String): OpenResumeEntry? = load()?.takeIf { it.uri == uri }
    fun save(entry: OpenResumeEntry)
    /** 清空全部检查点记录（「忘记最近文件」）；默认空实现。 */
    fun clear() {}
    /** URI 读取授权是否仍有效；默认放行（内存假实现 / 资源 URI）。 */
    fun isUriAccessible(uri: String): Boolean = true
}

/** 一帧源图像的 ARGB 像素快照（控制器拥有 IntArray，不接触 Bitmap）。 */
data class FramePixels(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
)

/** 打开结果：成功携带元数据与首帧；失败携带错误键（media_unreadable / frame_limit）。 */
sealed interface MediaOpenResult {
    data class Opened(
        val durationMs: Long,
        val isVideo: Boolean,
        val hasAudioTrack: Boolean,
        val title: String,
        val firstFrame: FramePixels,
        val layoutHint: io.github.boulea7.openstereo.stereo.SourceLayout? = null,
    ) : MediaOpenResult

    data class Failed(val errorKey: String) : MediaOpenResult
}

/**
 * 媒体源端口：一个实例对应一次打开的解码器/图像源，串行使用、用完 [close]。
 *
 * `open` 允许异步解码首帧，结果经 [callback] 回投（实现负责线程）；
 * [renderAt] 按媒体时间取帧，[exact]=true 用于 seek/暂停精确帧。
 */
interface MediaFrameSource {
    val duration: Long
    val hasAudioTrack: Boolean
    val isVideo: Boolean

    fun open(uri: String, videoHint: Boolean?, callback: (MediaOpenResult) -> Unit)
    fun renderAt(timeMs: Long, exact: Boolean): FramePixels?
    fun close()
}

/** 媒体源工厂：每次打开创建新源（代际丢弃时旧源可独立关闭）。 */
fun interface MediaSourceFactory {
    fun create(): MediaFrameSource
}

/**
 * 深度引擎端口。[DepthResult.depth] 为与帧同尺寸的 0..255 灰度 IntArray
 * （白近黑远）；控制器负责转 FloatArray 并交给 StereoConverter。
 * 失败以异常或 null 表达，控制器回退 QUICK 并置 model_unavailable。
 */
data class DepthResult(
    val depth: IntArray?,
    val backend: String,
    val elapsedMs: Long,
    val standardSeparation: Float = 0.0055f,
    val fallbackKey: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DepthResult) return false
        return fallbackKey == other.fallbackKey && backend == other.backend && elapsedMs == other.elapsedMs && standardSeparation == other.standardSeparation &&
            depth.contentEquals(other.depth)
    }

    override fun hashCode(): Int {
        var result = depth?.contentHashCode() ?: 0
        result = 31 * result + backend.hashCode()
        result = 31 * result + elapsedMs.hashCode()
        result = 31 * result + standardSeparation.hashCode()
        return 31 * result + (fallbackKey?.hashCode() ?: 0)
    }
}

interface DepthEnginePort {
    val backendName: String
    fun depthFor(frame: FramePixels, mode: DepthMode, mapUri: String?): DepthResult
    fun close()
}

fun interface DepthEngineFactory {
    fun create(): DepthEnginePort
}

/**
 * 音频端口：封装原声音轨、音频时钟、焦点与降级。
 * 焦点 transient 丢失 / 自然结束经回调通知控制器（生产实现由 MovieAudio 转发）。
 */
interface AudioPort {
    var onInterrupted: ((positionMs: Long) -> Unit)?
    var onEnded: ((positionMs: Long) -> Unit)?

    fun prepare(uri: String, onReady: (available: Boolean) -> Unit)
    /** 从 [positionMs] 开始播放；返回 false 表示启动失败（焦点拒绝/解码器不可用）。 */
    fun play(positionMs: Long): Boolean
    fun pause()
    fun seekTo(positionMs: Long)
    fun setMuted(muted: Boolean)
    /** 音频媒体时钟位置；未活跃时返回 null。 */
    fun positionMs(): Long?
    fun release()
}

fun interface AudioPortFactory {
    fun create(): AudioPort
}
