package io.github.boulea7.openstereo.core

import java.util.Locale

/**
 * 时间注入的播放时钟（WP3 确定性核心）。
 *
 * 时钟口径与 stereo-viewer 蓝本 `ViewerController.mediaTime()` 一致：
 * - 音频活跃且拿到音频位置时，画面时间以音频媒体时钟为准；
 * - 无音轨 / 音频失败 / 音频中断时，用锚点推算
 *   `anchorMs + (nowElapsed() - anchorElapsed)`；
 * - 结果始终 clamp 到 `[0, durationMs]`。
 *
 * 本类不依赖 Android：[nowElapsed] 由调用方注入
 * （生产传 `SystemClock::elapsedRealtime`，JVM 测试传手动时钟），
 * 因此播放时序可以在纯 JVM 单测中完全确定性驱动。
 */
class PlaybackClock(
    private val nowElapsed: () -> Long,
) {
    /** 当前媒体时长（ms）；控制器在打开媒体后设置，负数按 0 处理。 */
    var durationMs: Long = 0L
        set(value) {
            field = value.coerceAtLeast(0L)
        }

    private var anchorMs: Long = 0L
    private var anchorElapsed: Long = 0L

    /**
     * 以显式 elapsed 时间重置锚点。
     *
     * @param positionMs 锚点媒体位置（ms），负数按 0 处理。
     * @param elapsed 与注入时钟同一口径的当前 elapsed 读数。
     */
    fun reset(positionMs: Long, elapsed: Long) {
        anchorMs = positionMs.coerceAtLeast(0L)
        anchorElapsed = elapsed
    }

    /** 把时钟冻结在 [ms]：锚点位置为 [ms]，锚点时间取当前注入时钟读数。 */
    fun freezeAt(ms: Long) {
        anchorMs = ms.coerceAtLeast(0L)
        anchorElapsed = nowElapsed()
    }

    /**
     * 当前播放位置（ms）。
     *
     * @param audioPositionMs 音频端口报告的位置；仅在 [audioActive] 为 true 时采用。
     * @param audioActive 音频时钟是否可用（有音轨且 prepare/play 成功、未被焦点中断）。
     */
    fun positionMs(audioPositionMs: Long?, audioActive: Boolean): Long {
        val raw = if (audioActive && audioPositionMs != null) {
            audioPositionMs
        } else {
            anchorMs + (nowElapsed() - anchorElapsed)
        }
        return raw.coerceIn(0L, durationMs)
    }
}

/**
 * 把毫秒格式化为 `m:ss`；达到 1 小时为 `h:mm:ss`。
 * 负数按 0 处理；始终使用 [Locale.ROOT]，避免阿拉伯数字等区域格式差异。
 */
fun formatClock(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}
