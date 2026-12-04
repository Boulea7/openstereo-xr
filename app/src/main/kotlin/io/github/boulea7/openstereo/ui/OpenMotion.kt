package io.github.boulea7.openstereo.ui

import androidx.compose.animation.core.tween
import io.github.boulea7.openstereo.tokens.OpenTokens

/**
 * 动效降级策略（WP7 设置「减少动效」）。
 *
 * v0.1 动效极少（无粒子 / 无转场动画库）；所有 Compose 淡入 / 过渡统一经
 * [fadeDurationMs] 取时长：关闭减少动效时用 [OpenTokens.FADE_DURATION_MS]
 * （150ms），开启时降为 0（即时呈现）。真机面板过渡由 PICO Subwindow 宿主
 * 控制，本策略覆盖应用内横幅 / 加载层等自有动画。
 */
object OpenMotion {
    const val FULL_FADE_MS: Int = OpenTokens.FADE_DURATION_MS
    const val REDUCED_FADE_MS: Int = 0

    /** 减少动效开启 → 0ms；否则标准 150ms 淡入。 */
    fun fadeDurationMs(reduceMotion: Boolean): Int =
        if (reduceMotion) REDUCED_FADE_MS else FULL_FADE_MS

    /** 供 `fadeIn(tween(...))` / `animate*AsState` 使用的时长规格。 */
    fun <T> tweenSpec(reduceMotion: Boolean, delayMillis: Int = 0) =
        tween<T>(durationMillis = fadeDurationMs(reduceMotion), delayMillis = delayMillis)
}
