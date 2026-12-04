package io.github.boulea7.openstereo.core

import kotlin.math.abs

/**
 * 键盘焦点目标。路由策略据此区分「主播放按钮聚焦」「进度条聚焦」与其他焦点。
 */
enum class FocusTarget {
    /** 播放/暂停主按钮持有焦点：Space/Enter 触发播放切换。 */
    PLAY_BUTTON,

    /** 进度 Slider 持有焦点：方向键交给 Slider 原生 ±1%，策略不拦截。 */
    SLIDER,

    /** 其他焦点（顶栏按钮、面板、画面等）。 */
    OTHER,
}

/** 键盘快捷键经 [PlaybackPolicy.routeKey] 得到的动作。 */
enum class KeyAction {
    TOGGLE_PLAY,
    SEEK_BACK_5,
    SEEK_FORWARD_5,
    SEEK_BACK_15,
    SEEK_FORWARD_15,
    MUTE_TOGGLE,
    CLOSE_PANEL,
    NONE,
}

/**
 * 一次物理键盘按键的纯数据描述。
 *
 * [keyCode] 取值与 `android.view.KeyEvent` 常量一致（见 [KeyCodes]）；
 * core 包不 import Android，保证 JVM 单测与核心逻辑无框架依赖。
 */
data class KeyPress(
    val keyCode: Int,
    val shift: Boolean,
    val focus: FocusTarget,
    val isVideo: Boolean,
)

/** 与 `android.view.KeyEvent` 对齐的键码常量（值在 Android SDK 中稳定）。 */
object KeyCodes {
    const val KEYCODE_ESCAPE: Int = 111
    const val KEYCODE_M: Int = 82
    const val KEYCODE_SPACE: Int = 62
    const val KEYCODE_ENTER: Int = 66
    const val KEYCODE_DPAD_LEFT: Int = 21
    const val KEYCODE_DPAD_RIGHT: Int = 22
}

/**
 * 三档立体强度预设（SPEC §4.2 / §6.4）。
 *
 * 预设只是滑块强度的快捷取值，不引入额外几何参数；所有取值仍受
 * [PlaybackPolicy.amplitudePx] 的 1% 单眼宽硬限约束。
 */
enum class StrengthPreset(val strength: Float) {
    COMFORT(0.30f),
    STANDARD(0.45f),
    STRONG(0.80f);

    companion object {
        /** 滑块值与预设匹配的默认容差（1 个百分点，吸收滑块进度浮点误差）。 */
        const val MATCH_EPSILON: Float = 0.01f

        /** 返回与 [strength] 最接近且在 [epsilon] 内的预设；无匹配返回 null。 */
        fun matchPreset(strength: Float, epsilon: Float = MATCH_EPSILON): StrengthPreset? =
            entries.firstOrNull { abs(it.strength - strength) <= epsilon }
    }
}

/**
 * 播放控制纯策略：键盘路由、跳转 clamp、预设匹配与视差像素硬限。
 *
 * 全部为无状态纯函数 / 常量，由 `OpenActivity` 的按键链与控制器调用，
 * 矩阵在 `OpenPlaybackPolicyTest` 中锁定。
 */
object PlaybackPolicy {
    /** 普通左右方向键跳转步长（ms）。 */
    const val SEEK_STEP_MS: Long = 5_000L

    /** Shift + 左右方向键跳转步长（ms）。 */
    const val SEEK_SHIFT_STEP_MS: Long = 15_000L

    /** 视差幅度相对单眼帧宽的系数（strength=1 时为帧宽 1%，几何硬限）。 */
    const val STRENGTH_AMPLITUDE_FRACTION: Float = 0.01f

    /**
     * 按键路由（SPEC §5.2 / §6.5 映射表）：
     *
     * 1. `Esc` 始终 → [KeyAction.CLOSE_PANEL]（控制器按面板状态决定是否消费）；
     * 2. `M` → [KeyAction.MUTE_TOGGLE]（无音轨时控制器忽略）；
     * 3. `Space`/`Enter` 且焦点在播放按钮 → [KeyAction.TOGGLE_PLAY]；
     * 4. 全局 `Space` 仅在焦点为 [FocusTarget.OTHER] 且当前是视频时切换播放；
     * 5. 左右方向键：焦点在 Slider 时返回 [KeyAction.NONE]（Slider 原生 ±1%）；
     *    非视频返回 [KeyAction.NONE]（图片无 seek）；
     *    否则 Shift 切换 ±15s，普通 ±5s。
     */
    fun routeKey(press: KeyPress): KeyAction {
        when (press.keyCode) {
            KeyCodes.KEYCODE_ESCAPE -> return KeyAction.CLOSE_PANEL
            KeyCodes.KEYCODE_M -> return KeyAction.MUTE_TOGGLE
            KeyCodes.KEYCODE_SPACE, KeyCodes.KEYCODE_ENTER -> {
                if (press.focus == FocusTarget.PLAY_BUTTON) return KeyAction.TOGGLE_PLAY
                if (press.keyCode == KeyCodes.KEYCODE_SPACE &&
                    press.focus == FocusTarget.OTHER && press.isVideo
                ) {
                    return KeyAction.TOGGLE_PLAY
                }
                return KeyAction.NONE
            }
            KeyCodes.KEYCODE_DPAD_LEFT, KeyCodes.KEYCODE_DPAD_RIGHT -> {
                if (press.focus == FocusTarget.SLIDER) return KeyAction.NONE
                if (!press.isVideo) return KeyAction.NONE
                val backward = press.keyCode == KeyCodes.KEYCODE_DPAD_LEFT
                return when {
                    press.shift && backward -> KeyAction.SEEK_BACK_15
                    press.shift -> KeyAction.SEEK_FORWARD_15
                    backward -> KeyAction.SEEK_BACK_5
                    else -> KeyAction.SEEK_FORWARD_5
                }
            }
            else -> return KeyAction.NONE
        }
    }

    /** 把目标位置 clamp 到 `[0, durationMs]`；负时长按 0 处理。 */
    fun clampSeek(positionMs: Long, durationMs: Long): Long =
        positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))

    /** 跳转动作对应的带符号增量（ms）；非跳转动作返回 0。 */
    fun seekDelta(action: KeyAction): Long = when (action) {
        KeyAction.SEEK_BACK_5 -> -SEEK_STEP_MS
        KeyAction.SEEK_FORWARD_5 -> SEEK_STEP_MS
        KeyAction.SEEK_BACK_15 -> -SEEK_SHIFT_STEP_MS
        KeyAction.SEEK_FORWARD_15 -> SEEK_SHIFT_STEP_MS
        else -> 0L
    }

    /**
     * 视差幅度像素数：`strength.coerceIn(0,1) * width * 0.01` 向下取整，
     * 且不超过 `width * 0.01` 的取整硬上限。
     *
     * 与 vendored `StereoConverter.convert` 的 amplitude 公式同口径
     * （`strength * width * 0.01f`），供 UI/测试与控制器在合成前核对硬限。
     */
    fun amplitudePx(strength: Float, width: Int): Int {
        require(width > 0) { "width must be positive" }
        val safeStrength = if (strength.isFinite()) strength.coerceIn(0f, 1f) else 0f
        val hardMax = (width * STRENGTH_AMPLITUDE_FRACTION).toInt()
        val computed = (safeStrength * width * STRENGTH_AMPLITUDE_FRACTION).toInt()
        return computed.coerceAtMost(hardMax)
    }
}
