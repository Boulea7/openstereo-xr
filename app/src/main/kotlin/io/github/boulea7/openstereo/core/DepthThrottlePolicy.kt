package io.github.boulea7.openstereo.core

/**
 * 视频 MODEL 深度推理的请求节流策略（WP3 确定性核心）。
 *
 * 沿用 stereo-viewer `FrameDepth` 的「120 ms 节流 + 邻近深度复用」语义，
 * 但把判定抽成无 Android 依赖、时间注入的纯 Kotlin：
 * - 首次请求（尚未标记过）立即允许；
 * - 帧尺寸 key 变化（自适应档位 / 旋转 / 换源）立即允许；
 * - 代际变化（seek / 换源 / 深度模式切换）立即允许；
 * - 同一尺寸与代际下，距上次 [markRequested] 不足 [minIntervalMs] 时拒绝，
 *   调用方在此期间复用 [LatestDepthCache] 中的最近深度。
 */
class DepthThrottlePolicy(
    private val nowElapsed: () -> Long,
    val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
) {
    private var lastRequestAt: Long? = null
    private var lastSizeKey: String? = null
    private var lastGeneration: Long = NO_GENERATION

    /** 清空全部节流记忆（换源 / 深度会话重置时调用）。 */
    fun reset() {
        lastRequestAt = null
        lastSizeKey = null
        lastGeneration = NO_GENERATION
    }

    /**
     * 是否应提交一次新的深度推理。
     *
     * @param sizeKey 当前帧尺寸标识（如 `"384x216"`）。
     * @param generation 深度代际（seek / 换源 / 模式切换时递增）。
     */
    fun shouldRequest(sizeKey: String, generation: Long): Boolean {
        val lastAt = lastRequestAt
        if (lastAt == null) return true
        if (sizeKey != lastSizeKey || generation != lastGeneration) return true
        return nowElapsed() - lastAt >= minIntervalMs
    }

    /** 记录一次已提交的推理请求，时间取注入时钟。 */
    fun markRequested(sizeKey: String, generation: Long) {
        markRequested(sizeKey, generation, nowElapsed())
    }

    /** 记录一次已提交的推理请求（显式时间，供确定性测试使用）。 */
    fun markRequested(sizeKey: String, generation: Long, now: Long) {
        lastRequestAt = now
        lastSizeKey = sizeKey
        lastGeneration = generation
    }

    companion object {
        /** 深度推理最小请求间隔（ms），与 FrameDepth 冻结常量一致。 */
        const val DEFAULT_MIN_INTERVAL_MS = 120L

        private const val NO_GENERATION = Long.MIN_VALUE
    }
}

/**
 * 单槽最近值缓存：节流窗口内复用最近一次深度结果，
 * 避免每个渲染帧都提交推理。
 */
class LatestDepthCache<T> {
    private var slot: T? = null

    fun put(value: T) {
        slot = value
    }

    fun get(): T? = slot

    fun clear() {
        slot = null
    }
}
