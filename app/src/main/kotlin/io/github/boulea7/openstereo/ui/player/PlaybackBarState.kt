package io.github.boulea7.openstereo.ui.player

import kotlin.math.max

/**
 * W2 进度条拖拽的纯状态机（WP6，任务书 PlayerControlsStateTest）。
 *
 * 真实播放位置由 [io.github.boulea7.openstereo.app.OpenStereoController] 的
 * StateFlow 持有；本类只负责「拖拽本地态 → 松手一次提交」的生命周期与比例换算，
 * 不依赖 Compose / Android，可在纯 JVM 确定性测试：
 *
 * - [beginDrag] / [updateDrag] 只更新本地 [ratio]，**绝不**调用 seek  sink；
 * - [finishDrag] 把最终比例换算成毫秒并**恰好提交一次**（经 [commitSeek] 与
 *   [committedPositions] 记录），随后回到非拖拽态；
 * - [cancelDrag]（手势取消 / 中断）丢弃本地态，**不提交**。
 */
class PlaybackBarState(
    private val commitSeek: ((positionMs: Long) -> Unit)? = null,
) {
    /** 是否正在拖拽（本地预览态）。 */
    var dragging: Boolean = false
        private set

    /** 拖拽中的归一化比例 0..1（已钳制）。 */
    var ratio: Float = 0f
        private set

    /** 松手提交的位置记录（测试断言用）。 */
    val committedPositions: MutableList<Long> = mutableListOf()

    /** 提交次数（每次正常 finish 至多 +1）。 */
    val commitCount: Int get() = committedPositions.size

    /** 最近一次提交的位置；未提交过为 null。 */
    val lastCommittedPositionMs: Long? get() = committedPositions.lastOrNull()

    fun beginDrag(ratio: Float) {
        dragging = true
        updateDrag(ratio)
    }

    fun updateDrag(ratio: Float) {
        if (!dragging) return
        this.ratio = ratio.coerceIn(0f, 1f)
    }

    /**
     * 结束拖拽：按 [durationMs] 换算目标位置并提交一次。
     * @return 提交的位置毫秒；非拖拽态调用返回 null（不提交）。
     */
    fun finishDrag(durationMs: Long): Long? {
        if (!dragging) return null
        val target = ratioToPositionMs(ratio, durationMs)
        committedPositions.add(target)
        commitSeek?.invoke(target)
        reset()
        return target
    }

    /** 取消拖拽：丢弃本地比例，不提交。 */
    fun cancelDrag() {
        reset()
    }

    private fun reset() {
        dragging = false
        ratio = 0f
    }

    companion object {
        /** 归一化比例 → 媒体时间（ms）；时长非正按 0 处理。 */
        fun ratioToPositionMs(ratio: Float, durationMs: Long): Long {
            val duration = max(0L, durationMs)
            return (ratio.coerceIn(0f, 1f) * duration).toLong()
        }

        /** 媒体时间 → 归一化比例；时长非正返回 0。 */
        fun positionToRatio(positionMs: Long, durationMs: Long): Float {
            val duration = max(0L, durationMs)
            if (duration == 0L) return 0f
            return (positionMs.coerceIn(0L, duration) / duration.toFloat()).coerceIn(0f, 1f)
        }
    }
}

/**
 * 双时间格式化（WP6 C7）：不足 1 小时为 `M:SS`（分两位秒），
 * 超过 1 小时为 `H:MM:SS`。纯函数，由 PlayerControlsStateTest 锁定。
 */
fun formatClock(positionMs: Long): String {
    val totalSeconds = max(0L, positionMs) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
