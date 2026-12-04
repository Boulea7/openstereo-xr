package io.github.boulea7.openstereo.ui.player

import io.github.boulea7.openstereo.core.StrengthPreset
import kotlin.math.abs

/**
 * WP7 调整面板的纯交互状态机（任务书 AdjustPanelStateTest）。
 *
 * 权威设置在 [io.github.boulea7.openstereo.app.OpenStereoController] 的
 * StateFlow；本类只管理调整面板内的拖拽预览与提交节奏，不依赖 Compose /
 * Android，可在纯 JVM 确定性测试：
 *
 * - 强度滑块拖动时本地值即时更新；每变化 ≥5 个百分点（0.05）才产生一次
 *   实时 `setStrength` 发射（[updateDrag] 返回非 null 即应发射）；
 * - 松手 [finishDrag] 补发最终值，调用方随后持久化（控制器 forceCheckpoint）；
 * - 聚焦方向键 [keyStep]：普通 ±1%、Shift ±5%，立即发射并提交；
 * - 三档预设 [selectPreset] 与滑块双向同步（0.30 / 0.45 / 0.80）；
 * - [toggleCompare] 维护「对比原图」临时归零与原强度恢复；
 * - [toggleSwap] / [togglePair] 镜像两个开关语义。
 */
class AdjustPanelState(
    initialStrength: Float = StrengthPreset.STANDARD.strength,
) {
    /** 滑块当前显示的归一化强度 0..1（拖拽本地态优先）。 */
    var strength: Float = initialStrength.coerceIn(0f, 1f)
        private set

    /** 是否正在拖拽滑块。 */
    var dragging: Boolean = false
        private set

    /** 是否处于「对比原图」临时态（强度临时 0）。 */
    var comparing: Boolean = false
        private set

    /** 交换双眼开关镜像。 */
    var swapped: Boolean = false
        private set

    /** 左右对照开关镜像。 */
    var pairPreview: Boolean = false
        private set

    private var comparisonStrength: Float? = null
    private var lastEmittedPercent: Int = percentOf(initialStrength)

    /**
     * 控制器权威状态回流（预设 / 对比 / 恢复 / 换源后）。
     * 拖拽中不覆盖本地预览，避免拇指被状态回写拉回。
     */
    fun syncFromController(
        strength: Float,
        comparing: Boolean,
        swapped: Boolean,
        pairPreview: Boolean,
    ) {
        this.swapped = swapped
        this.pairPreview = pairPreview
        if (dragging) return
        this.strength = strength.coerceIn(0f, 1f)
        this.comparing = comparing
        if (!comparing) comparisonStrength = null
        lastEmittedPercent = percentOf(this.strength)
    }

    /** 开始拖拽；起始值也走一次发射判定。 */
    fun beginDrag(value: Float): Float? {
        dragging = true
        return ingest(value, forceEmit = true)
    }

    /** 拖拽中更新；返回本次应实时发射的强度（未达 0.05 步长返回 null）。 */
    fun updateDrag(value: Float): Float? {
        if (!dragging) return null
        return ingest(value, forceEmit = false)
    }

    private fun ingest(value: Float, forceEmit: Boolean): Float? {
        val v = value.coerceIn(0f, 1f)
        strength = v
        // 拖动离开对比零值即退出对比态。
        if (comparing) {
            comparing = false
            comparisonStrength = null
        }
        val percent = percentOf(v)
        return if (forceEmit || abs(percent - lastEmittedPercent) >= LIVE_STEP_PERCENT) {
            lastEmittedPercent = percent
            v
        } else {
            null
        }
    }

    /** 松手：结束拖拽并返回最终强度（调用方补发 + 持久化）；非拖拽返回 null。 */
    fun finishDrag(): Float? {
        if (!dragging) return null
        dragging = false
        lastEmittedPercent = percentOf(strength)
        return strength
    }

    /** 手势取消：丢弃拖拽生命周期（本地值保留为最后预览，由状态回流校正）。 */
    fun cancelDrag() {
        dragging = false
    }

    /**
     * 键盘方向键步长调整。
     * @param deltaRatio 归一化增量（±0.01 普通 / ±0.05 Shift）。
     * @return 调整后的强度（调用方实时 setStrength 并持久化）。
     */
    fun keyStep(deltaRatio: Float): Float {
        val next = (strength + deltaRatio).coerceIn(0f, 1f)
        strength = next
        comparing = false
        comparisonStrength = null
        lastEmittedPercent = percentOf(next)
        return next
    }

    /** 选择预设 chip：同步滑块到预设强度并退出对比；返回预设强度。 */
    fun selectPreset(preset: StrengthPreset): Float {
        strength = preset.strength
        comparing = false
        comparisonStrength = null
        lastEmittedPercent = percentOf(preset.strength)
        return preset.strength
    }

    /**
     * 对比原图 / 恢复立体切换。
     * @return 切换后滑块应显示的强度：进入对比返回 0；恢复返回保存的原强度。
     */
    fun toggleCompare(): Float {
        if (comparing) {
            val restore = comparisonStrength ?: StrengthPreset.STANDARD.strength
            comparing = false
            comparisonStrength = null
            strength = restore
            lastEmittedPercent = percentOf(restore)
            return restore
        }
        comparisonStrength = strength
        comparing = true
        strength = 0f
        lastEmittedPercent = 0
        return 0f
    }

    /** 切换交换双眼镜像，返回新态。 */
    fun toggleSwap(): Boolean {
        swapped = !swapped
        return swapped
    }

    /** 切换左右对照镜像，返回新态。 */
    fun togglePair(): Boolean {
        pairPreview = !pairPreview
        return pairPreview
    }

    /** 当前强度匹配的预设（滑块与 chip 双向高亮）；无匹配返回 null。 */
    fun matchedPreset(): StrengthPreset? = StrengthPreset.matchPreset(strength)

    /** 当前强度的百分比整数（0..100）。 */
    val strengthPercent: Int get() = percentOf(strength)

    companion object {
        /** 拖拽实时发射的最小百分点变化（任务书：每 ≥0.05）。 */
        const val LIVE_STEP_PERCENT = 5

        /** 聚焦方向键普通步长（1%）。 */
        const val KEY_STEP_RATIO = 0.01f

        /** 聚焦方向键 + Shift 步长（5%）。 */
        const val KEY_SHIFT_STEP_RATIO = 0.05f

        /** 归一化强度 → 四舍五入百分比整数。 */
        fun percentOf(strength: Float): Int =
            (strength.coerceIn(0f, 1f) * 100f + 0.5f).toInt().coerceIn(0, 100)

        /** 按键 Shift 状态 → 归一化步长（带方向由调用方按左右取符号）。 */
        fun keyStepRatio(shift: Boolean): Float =
            if (shift) KEY_SHIFT_STEP_RATIO else KEY_STEP_RATIO
    }
}
