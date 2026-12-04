package io.github.boulea7.openstereo.spatial

import io.github.boulea7.openstereo.core.PlaybackPolicy
import kotlin.math.floor

/**
 * 立体布局纯契约（WP8，SPEC §10 / §11 / §6.4）：把 SBS 整幅对、单眼半幅、
 * 送显宽高比、眼序映射与视差像素硬限集中为无 Android / Compose 依赖的
 * 纯 Kotlin 策略，由 [StereoLayoutPolicyTest] 锁定。
 *
 * 几何口径与冻结内核 `StereoConverter` 一致：输入帧是单眼源（宽 `eyeWidth`），
 * DIBR 输出 `eyeWidth * 2 × height` 的 SideBySide 整幅；`StereoImage` 的
 * `aspectRatio` 取整幅 SBS 宽高比的一半（即单眼宽高比）。
 */
object StereoLayoutPolicy {

    /** SPEC §10：视差相对单眼画宽的绝对硬限（2%）。 */
    const val MAX_PARALLAX_RATIO: Float = 0.02f

    /** 冻结 DIBR 内核系数：`amplitude = strength * eyeWidth * 0.01`（与 [PlaybackPolicy.STRENGTH_AMPLITUDE_FRACTION] 同值）。 */
    const val KERNEL_PARALLAX_FRACTION: Float = PlaybackPolicy.STRENGTH_AMPLITUDE_FRACTION

    /** SBS 整幅宽度必须为偶数（PICO StereoImage / 分眼要求）。 */
    fun isEvenPairWidth(pairWidth: Int): Boolean = pairWidth > 0 && pairWidth % 2 == 0

    /** 从 SBS 整幅宽度取单眼宽度；奇数宽度向下取整（调用方应先过 [isEvenPairWidth]）。 */
    fun eyeWidth(pairWidth: Int): Int = pairWidth.coerceAtLeast(0) / 2

    /** 整幅 SBS 宽高比 `pairWidth / pairHeight`。 */
    fun pairAspect(pairWidth: Int, pairHeight: Int): Double =
        pairWidth.toDouble() / pairHeight.coerceAtLeast(1)

    /**
     * 送显宽高比：`StereoImage(TextureLayout.SideBySide)` 的 `aspectRatio`
     * 传整幅 SBS 宽高比的一半（SPEC §11），结果即单眼画面宽高比。
     */
    fun displayAspectForStereo(pairAspect: Double): Double = pairAspect / 2.0

    /** 左眼源半区：`swap=false` 左眼取 SBS 左半；`swap=true` 交换两半输出。 */
    enum class EyeSourceHalf { LEFT, RIGHT }

    fun leftEyeSourceHalf(swap: Boolean): EyeSourceHalf =
        if (swap) EyeSourceHalf.RIGHT else EyeSourceHalf.LEFT

    /** 单眼画宽 2% 硬限对应的浮点像素。 */
    fun maxParallaxPx(eyeWidth: Int): Float = eyeWidth.coerceAtLeast(0) * MAX_PARALLAX_RATIO

    /** 2% 硬限的整数像素（向下取整，保证合成偏移绝不越限）。 */
    fun capParallaxPx(eyeWidth: Int): Int = floor(maxParallaxPx(eyeWidth).toDouble()).toInt()

    /**
     * 视差像素：先委托 [PlaybackPolicy.amplitudePx]（与冻结内核同口径的
     * `strength * eyeWidth * 0.01` 及 1% 取整硬限，StrengthPreset 三档取值
     * 均经此约束），再受 SPEC 2% 单眼宽绝对硬限 [capParallaxPx] 封顶。
     *
     * `strength = 0` 时返回 0，左右半幅逐像素等于原图（SPEC 验收项）。
     */
    fun parallaxPx(strength: Float, eyeWidth: Int): Int {
        if (eyeWidth <= 0) return 0
        val kernel = PlaybackPolicy.amplitudePx(strength, eyeWidth)
        return kernel.coerceAtMost(capParallaxPx(eyeWidth))
    }
}
