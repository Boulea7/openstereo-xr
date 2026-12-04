package io.github.boulea7.openstereo.data

import io.github.boulea7.openstereo.stereo.SourceLayout

/**
 * 按文件记忆的恢复条目（WP3 纯 Kotlin 数据契约）。
 *
 * 与 WP2 vendored `ResumeStore.ResumeEntry`（SharedPreferences + 持久授权、
 * 使用 `depth.DepthMode` 枚举）并存：本类是 WP4 `OpenStereoController`
 * 与 `CheckpointStore` 端口使用的可序列化快照，字段覆盖 SPEC §8.1 的全部
 * v0.1 设置（强度预设、高对比、减动效、引导关闭等）。
 *
 * [ResumeEntryCodec] 负责与 `Map<String, String>`（蛇形键）互转并做
 * 宽容归一化：任何坏值都回落到安全默认，`decode` 不抛异常。
 */
data class OpenResumeEntry(
    val uri: String,
    val title: String = "",
    val isVideo: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val strength: Float = DEFAULT_STRENGTH,
    val swapped: Boolean = false,
    val previewPair: Boolean = false,
    val muted: Boolean = false,
    val depthMode: String = DepthModeKeys.QUICK,
    val mapUri: String? = null,
    val strengthPreset: String? = null,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
    val guideDismissed: Boolean = false,
    val conversionEnabled: Boolean = false,
    val convergence: Float = 0.5f,
    val temporalSmooth: Boolean = true,
    val layoutOverride: SourceLayout? = null,
) {
    /** 编码为蛇形键的字符串 Map（null 可空字段编码为空串）。 */
    fun encode(): Map<String, String> = ResumeEntryCodec.encode(this)

    companion object {
        const val DEFAULT_STRENGTH = 0.45f
    }
}

/** 深度模式字符串键的合法取值（与 `app.DepthMode` 名称一致）。 */
object DepthModeKeys {
    const val QUICK = "QUICK"
    const val MODEL = "MODEL"
    const val MAP = "MAP"

    val ALL: Set<String> = setOf(QUICK, MODEL, MAP)
}

/**
 * [OpenResumeEntry] ↔ 蛇形 `Map<String,String>` 编解码器。
 *
 * 归一化规则（WP3 任务书）：
 * - `strength` 不可解析 / 非有限 → 0.45，随后 clamp 到 `[0,1]`；
 * - `depthMode` 非法 → `QUICK`；`MAP` 但没有 `mapUri` → `QUICK`；
 * - 时间字段负数 → 0；`positionMs > durationMs` 截断到 duration；
 * - 非视频条目 `positionMs` 强制为 0；
 * - 布尔只认字符串 `"true"`（其余一律 false）；
 * - 缺少 `uri`（空白）的记录返回 null；任何坏值都不抛异常。
 */
object ResumeEntryCodec {
    const val KEY_URI = "uri"
    const val KEY_TITLE = "title"
    const val KEY_IS_VIDEO = "is_video"
    const val KEY_DURATION_MS = "duration_ms"
    const val KEY_POSITION_MS = "position_ms"
    const val KEY_STRENGTH = "strength"
    const val KEY_SWAPPED = "swapped"
    const val KEY_PREVIEW_PAIR = "preview_pair"
    const val KEY_MUTED = "muted"
    const val KEY_DEPTH_MODE = "depth_mode"
    const val KEY_MAP_URI = "map_uri"
    const val KEY_STRENGTH_PRESET = "strength_preset"
    const val KEY_HIGH_CONTRAST = "high_contrast"
    const val KEY_REDUCE_MOTION = "reduce_motion"
    const val KEY_GUIDE_DISMISSED = "guide_dismissed"

    private const val KEY_CONVERSION = "conversion_enabled"
    private const val KEY_CONVERGENCE = "convergence"
    private const val KEY_SMOOTH = "temporal_smooth"
    private const val KEY_LAYOUT = "source_layout"
    internal val profileKeys = setOf(
        KEY_CONVERSION, KEY_CONVERGENCE, KEY_SMOOTH, KEY_LAYOUT, KEY_STRENGTH, KEY_STRENGTH_PRESET,
        KEY_DEPTH_MODE, KEY_SWAPPED, KEY_MAP_URI,
    )

    fun encode(entry: OpenResumeEntry): Map<String, String> = linkedMapOf(
        KEY_URI to entry.uri,
        KEY_CONVERSION to entry.conversionEnabled.toString(),
        KEY_CONVERGENCE to entry.convergence.toString(),
        KEY_SMOOTH to entry.temporalSmooth.toString(),
        KEY_LAYOUT to entry.layoutOverride?.name.orEmpty(),
        KEY_TITLE to entry.title,
        KEY_IS_VIDEO to entry.isVideo.toString(),
        KEY_DURATION_MS to entry.durationMs.toString(),
        KEY_POSITION_MS to entry.positionMs.toString(),
        KEY_STRENGTH to entry.strength.toString(),
        KEY_SWAPPED to entry.swapped.toString(),
        KEY_PREVIEW_PAIR to entry.previewPair.toString(),
        KEY_MUTED to entry.muted.toString(),
        KEY_DEPTH_MODE to entry.depthMode,
        KEY_MAP_URI to (entry.mapUri ?: ""),
        KEY_STRENGTH_PRESET to (entry.strengthPreset ?: ""),
        KEY_HIGH_CONTRAST to entry.highContrast.toString(),
        KEY_REDUCE_MOTION to entry.reduceMotion.toString(),
        KEY_GUIDE_DISMISSED to entry.guideDismissed.toString(),
    )

    /**
     * 解码并归一化。`map` 为 null 或缺少有效 `uri` 时返回 null；
     * 其余字段全部宽容解析，绝不抛出。
     */
    fun decode(map: Map<String, String>?): OpenResumeEntry? {
        if (map == null) return null
        val uri = map[KEY_URI]?.takeIf { it.isNotBlank() } ?: return null

        val isVideo = map[KEY_IS_VIDEO] == TRUE
        val duration = parseNonNegativeLong(map[KEY_DURATION_MS])
        val rawPosition = parseNonNegativeLong(map[KEY_POSITION_MS])
        val position = when {
            !isVideo -> 0L
            rawPosition > duration -> duration
            else -> rawPosition
        }

        val strength = normalizeStrength(map[KEY_STRENGTH])

        var depthMode = map[KEY_DEPTH_MODE]?.takeIf { it in DepthModeKeys.ALL }
            ?: DepthModeKeys.QUICK
        val mapUri = map[KEY_MAP_URI]?.takeIf { it.isNotBlank() }
        if (depthMode == DepthModeKeys.MAP && mapUri == null) {
            depthMode = DepthModeKeys.QUICK
        }

        return OpenResumeEntry(
            uri = uri,
            conversionEnabled = map[KEY_CONVERSION] == TRUE,
            convergence = map[KEY_CONVERGENCE]?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f,
            temporalSmooth = map[KEY_SMOOTH] != "false",
            layoutOverride = SourceLayout.entries.find { it.name == map[KEY_LAYOUT] },
            title = map[KEY_TITLE].orEmpty(),
            isVideo = isVideo,
            durationMs = duration,
            positionMs = position,
            strength = strength,
            swapped = map[KEY_SWAPPED] == TRUE,
            previewPair = map[KEY_PREVIEW_PAIR] == TRUE,
            muted = map[KEY_MUTED] == TRUE,
            depthMode = depthMode,
            mapUri = mapUri,
            strengthPreset = map[KEY_STRENGTH_PRESET]?.takeIf { it.isNotBlank() },
            highContrast = map[KEY_HIGH_CONTRAST] == TRUE,
            reduceMotion = map[KEY_REDUCE_MOTION] == TRUE,
            guideDismissed = map[KEY_GUIDE_DISMISSED] == TRUE,
        )
    }

    /** 强度：不可解析 / 非有限 → 默认 0.45；然后 clamp 到 [0,1]。 */
    private fun normalizeStrength(raw: String?): Float {
        val parsed = raw?.toFloatOrNull()
        if (parsed == null || !parsed.isFinite()) return OpenResumeEntry.DEFAULT_STRENGTH
        return parsed.coerceIn(0f, 1f)
    }

    private fun parseNonNegativeLong(raw: String?): Long =
        raw?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

    private const val TRUE = "true"
}
