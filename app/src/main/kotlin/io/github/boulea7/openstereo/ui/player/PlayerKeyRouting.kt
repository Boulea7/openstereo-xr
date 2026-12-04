package io.github.boulea7.openstereo.ui.player

import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.core.FocusTarget
import io.github.boulea7.openstereo.core.KeyAction
import io.github.boulea7.openstereo.core.KeyPress
import io.github.boulea7.openstereo.core.PlaybackPolicy

/**
 * W2 键盘路由的焦点判定与 [KeyPress] 构造（WP6）。
 *
 * Activity.onKeyDown 把物理按键交给 [routeAndApply]：先由 [PlayerKeyFocus]
 * （Compose 焦点变化回写）判定当前焦点目标，构造纯数据 [KeyPress]，再经
 * [PlaybackPolicy.routeKey] 得到 [KeyAction]，最后由 [applyAction] 落到控制器。
 * 进度 Slider 聚焦时方向键由 Slider 自身处理（策略返回 NONE，不拦截）；
 * 播放按钮聚焦时 Space/Enter 切换播放；其它焦点下 Space 全局切换视频播放。
 */
object PlayerKeyRouting {

    /** 由播放按钮 / 进度条的聚焦状态推导核心 [FocusTarget]。 */
    fun focusTarget(playFocused: Boolean, sliderFocused: Boolean): FocusTarget = when {
        playFocused -> FocusTarget.PLAY_BUTTON
        sliderFocused -> FocusTarget.SLIDER
        else -> FocusTarget.OTHER
    }

    /** 构造与 `android.view.KeyEvent` 键码对齐的纯数据按键描述。 */
    fun toKeyPress(keyCode: Int, shift: Boolean, focus: FocusTarget, isVideo: Boolean): KeyPress =
        KeyPress(keyCode = keyCode, shift = shift, focus = focus, isVideo = isVideo)

    /** 跳转动作对应的目标位置（已 clamp）；非跳转动作返回 null。 */
    fun seekTargetMs(state: OpenState, action: KeyAction): Long? {
        val delta = PlaybackPolicy.seekDelta(action)
        if (delta == 0L) return null
        return PlaybackPolicy.clampSeek(state.positionMs + delta, state.durationMs)
    }

    /**
     * 把路由动作应用到控制器。
     * @return true 表示按键已被消费；[KeyAction.NONE] 或返回 false 的 back
     *         （控制器无面板可关）交给 Activity / 系统默认链。
     */
    fun applyAction(action: KeyAction, state: OpenState, controller: OpenStereoController): Boolean =
        when (action) {
            KeyAction.TOGGLE_PLAY -> {
                controller.togglePlay()
                true
            }
            KeyAction.SEEK_BACK_5,
            KeyAction.SEEK_FORWARD_5,
            KeyAction.SEEK_BACK_15,
            KeyAction.SEEK_FORWARD_15,
            -> {
                val target = seekTargetMs(state, action) ?: return false
                controller.seek(target)
                true
            }
            KeyAction.MUTE_TOGGLE -> {
                controller.toggleMute()
                true
            }
            KeyAction.CLOSE_PANEL -> controller.handleBack()
            KeyAction.NONE -> false
        }

    /** 一站式：KeyEvent 键码 + 焦点 → 策略 → 控制器；返回是否消费。 */
    fun routeAndApply(
        keyCode: Int,
        shift: Boolean,
        state: OpenState,
        controller: OpenStereoController,
        focus: FocusTarget = PlayerKeyFocus.target,
    ): Boolean {
        val press = toKeyPress(keyCode, shift, focus, state.isVideo)
        val action = PlaybackPolicy.routeKey(press)
        return applyAction(action, state, controller)
    }
}

/**
 * Compose 焦点 → Activity 按键路由的轻量回写槽。PlaybackBar 主播放钮与
 * 进度 Slider 的 `onFocusChanged` 更新这里；Activity.onKeyDown 在 Compose
 * 未消费按键时读取 [target]。进程内单例即可（同一时刻只有一个焦点控件）。
 */
object PlayerKeyFocus {
    @Volatile
    var playFocused: Boolean = false

    @Volatile
    var sliderFocused: Boolean = false

    val target: FocusTarget
        get() = PlayerKeyRouting.focusTarget(playFocused, sliderFocused)

    /** 测试 / 截图复位。 */
    fun reset() {
        playFocused = false
        sliderFocused = false
    }
}
