package io.github.boulea7.openstereo.spatial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.pico.spatial.ui.platform.ControllerHapticConfiguration
import com.pico.spatial.ui.platform.HandController
import com.pico.spatial.ui.platform.HandControllerHapticType
import com.pico.spatial.ui.platform.LocalHandControllerHaptic
import com.pico.spatial.ui.platform.SpatialHandControllerHaptic

/**
 * OpenStereo「Zero Hover Buzz」红线（WP8，镜像 wordspace 已验证配置）：
 * hover / press / step / none 四类系统自动震动全部关闭——被动视线扫过与
 * 射线移动不产生马达疲劳；只有 UI 在明确提交点经 [OpenHapticPort] 给一次
 * 刻意短脉冲。由 `OpenStereoApp` 在两个 WindowContainer 的 PicoTheme 内通过
 * `LocalControllerHapticConfiguration` 提供。
 */
val ZeroHoverBuzzHapticConfiguration: ControllerHapticConfiguration =
    ControllerHapticConfiguration(
        hover = HandControllerHapticType.None,
        press = HandControllerHapticType.None,
        step = HandControllerHapticType.None,
        none = HandControllerHapticType.None,
    )

/**
 * 刻意触觉动作（WP8）：覆盖 SPEC §6.5 / WP6-WP7 的全部提交与错误回执点。
 * 每个动作的脉冲参数由 [HapticPolicy] 纯策略锁定，JVM 测试全覆盖。
 */
enum class HapticAction {
    /** 打开文件 / 深度图（捏合提交）。 */
    OPEN_FILE,

    /** 播放 / 暂停切换。 */
    TOGGLE_PLAY,

    /** 进度拖拽松手提交跳转。 */
    SEEK_COMMIT,

    /** 深度模式分段切换（QUICK / MODEL）。 */
    MODE_SWITCH,

    /** 三档预设 chip。 */
    PRESET,

    /** 交换双眼开关。 */
    SWAP,

    /** 对比原图 / 恢复立体切换。 */
    COMPARE,

    /** 深度图宽高比 / 模型不可用等错误回执（区别于确认的强提示）。 */
    MAP_ERROR,

    /** 破坏性操作（移除深度图等）。 */
    DESTRUCTIVE,
}

/** 一次手柄脉冲的刻意参数；取值范围与 PICO `custom(...).coerceToValidRange()` 对齐。 */
data class HapticPattern(
    val level: Int,
    val frequencyHz: Int,
    val durationMs: Int,
)

/**
 * 触觉策略（纯 Kotlin，无 Android 依赖）：[HapticAction] → [HapticPattern]。
 * 三个语义通道的基准三元组与 wordspace 真机口径一致：
 * commitPinch 45/180/18、confirmSelection 32/220/14、destructiveConfirm 68/120/28。
 */
object HapticPolicy {
    const val LEVEL_MIN = 0
    const val LEVEL_MAX = 100
    const val FREQUENCY_MIN_HZ = 50
    const val FREQUENCY_MAX_HZ = 500
    const val DURATION_MIN_MS = 5
    const val DURATION_MAX_MS = 200

    fun patternFor(action: HapticAction): HapticPattern = when (action) {
        HapticAction.OPEN_FILE -> HapticPattern(level = 45, frequencyHz = 180, durationMs = 18)
        HapticAction.SEEK_COMMIT -> HapticPattern(level = 45, frequencyHz = 180, durationMs = 18)
        HapticAction.TOGGLE_PLAY -> HapticPattern(level = 32, frequencyHz = 220, durationMs = 14)
        HapticAction.MODE_SWITCH -> HapticPattern(level = 32, frequencyHz = 220, durationMs = 14)
        HapticAction.PRESET -> HapticPattern(level = 32, frequencyHz = 220, durationMs = 14)
        HapticAction.SWAP -> HapticPattern(level = 32, frequencyHz = 220, durationMs = 14)
        HapticAction.COMPARE -> HapticPattern(level = 32, frequencyHz = 220, durationMs = 14)
        HapticAction.MAP_ERROR -> HapticPattern(level = 72, frequencyHz = 96, durationMs = 42)
        HapticAction.DESTRUCTIVE -> HapticPattern(level = 68, frequencyHz = 120, durationMs = 28)
    }

    /** 参数是否落在 PICO custom 触觉的合法区间。 */
    fun isValid(pattern: HapticPattern): Boolean =
        pattern.level in LEVEL_MIN..LEVEL_MAX &&
            pattern.frequencyHz in FREQUENCY_MIN_HZ..FREQUENCY_MAX_HZ &&
            pattern.durationMs in DURATION_MIN_MS..DURATION_MAX_MS
}

/**
 * 刻意触觉端口：UI 层只依赖三个提交反馈 + 一个策略动作回执；生产实现是
 * [SpatialOpenHaptics]，JVM / Roborazzi 截图测试注入 [NoopOpenHaptics]，
 * 使真实页面树无需 PICO 触觉 CompositionLocal 即可渲染。
 */
interface OpenHapticPort {
    /** 普通捏合提交（打开文件、拖拽松手提交）。 */
    fun commitPinch()

    /** 选择 / 切换确认（播放、模式、预设、交换、对比）。 */
    fun confirmSelection()

    /** 破坏性操作（移除深度图）的更强脉冲。 */
    fun destructiveConfirm()

    /**
     * 按 [HapticAction] 走 [HapticPolicy] 的动作模式（错误回执等）。
     * 默认映射到三个语义通道；生产实现覆盖为逐动作策略脉冲。
     */
    fun cue(action: HapticAction) {
        when (action) {
            HapticAction.OPEN_FILE,
            HapticAction.SEEK_COMMIT,
            -> commitPinch()
            HapticAction.TOGGLE_PLAY,
            HapticAction.MODE_SWITCH,
            HapticAction.PRESET,
            HapticAction.SWAP,
            HapticAction.COMPARE,
            -> confirmSelection()
            HapticAction.MAP_ERROR,
            HapticAction.DESTRUCTIVE,
            -> destructiveConfirm()
        }
    }
}

/** 截图 / 预览 / 非 PICO 环境的空实现。 */
object NoopOpenHaptics : OpenHapticPort {
    override fun commitPinch() = Unit
    override fun confirmSelection() = Unit
    override fun destructiveConfirm() = Unit
    override fun cue(action: HapticAction) = Unit
}

/**
 * 基于 PICO Spatial SDK 6.3.4 [LocalHandControllerHaptic] 的刻意提交触觉。
 * 所有调用 try/catch 兜底：非头显环境（预览 / 单测）静默 no-op，不崩溃。
 */
class SpatialOpenHaptics(
    private val platformHaptic: SpatialHandControllerHaptic,
) : OpenHapticPort {

    override fun commitPinch() {
        val p = HapticPolicy.patternFor(HapticAction.OPEN_FILE)
        pulse(p.level, p.frequencyHz, p.durationMs)
    }

    override fun confirmSelection() {
        val p = HapticPolicy.patternFor(HapticAction.PRESET)
        pulse(p.level, p.frequencyHz, p.durationMs)
    }

    override fun destructiveConfirm() {
        val p = HapticPolicy.patternFor(HapticAction.DESTRUCTIVE)
        pulse(p.level, p.frequencyHz, p.durationMs)
    }

    override fun cue(action: HapticAction) {
        val p = HapticPolicy.patternFor(action)
        pulse(p.level, p.frequencyHz, p.durationMs)
    }

    /**
     * 发出一次自定义脉冲；参数先 coerce 到合法区间再经 SDK
     * `coerceToValidRange()` 二次收敛，平台调用异常静默吞掉。
     */
    fun pulse(
        level: Int = 45,
        frequencyHz: Int = 180,
        durationMs: Int = 18,
        hand: HandController = HandController.Right,
    ) {
        val customType = HandControllerHapticType.custom(
            level = level.coerceIn(HapticPolicy.LEVEL_MIN, HapticPolicy.LEVEL_MAX),
            frequency = frequencyHz.coerceIn(HapticPolicy.FREQUENCY_MIN_HZ, HapticPolicy.FREQUENCY_MAX_HZ),
            duration = durationMs.coerceIn(HapticPolicy.DURATION_MIN_MS, HapticPolicy.DURATION_MAX_MS),
        ).coerceToValidRange()
        try {
            platformHaptic.feedback(customType, hand)
        } catch (_: Throwable) {
            // 非 PICO 运行时 / 触觉服务不可用：静默。
        }
    }
}

/** 生产窗口组合中取平台触觉句柄并记住 [SpatialOpenHaptics]。 */
@Composable
fun rememberOpenHaptics(): OpenHapticPort {
    val platformHaptic = LocalHandControllerHaptic.current
    return remember(platformHaptic) { SpatialOpenHaptics(platformHaptic) }
}

/**
 * 跨窗口 / 子窗的触觉端口注入点。两个 WindowContainer 分支不共享
 * CompositionLocal 作用域，故各窗口宿主分别 provide；默认值为 Noop，
 * 保证未注入的纯内容树（截图 / 预览）安全。
 */
val LocalOpenHapticPort = staticCompositionLocalOf<OpenHapticPort> { NoopOpenHaptics }
