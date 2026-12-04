package io.github.boulea7.openstereo.i18n

import java.util.Locale

/**
 * OpenStereo 运行时双语文案键表（WP1 骨架 7 键；完整 v0.1 键表在 WP3 落地）。
 *
 * 约定与 wordspace/photospace 一致：Android 资源只保留 `app_name`，
 * 所有用户可见文案走 [OpenCopy]，由 [OpenI18n] 按系统语言选择；
 * [OpenI18n.overrideLanguage] 是测试 / 未来应用内语言切换的接缝。
 * 带占位符的键在全表阶段用 lambda 表达，两语占位顺序保持一致。
 */
interface OpenCopy {
    /** 应用名（与 res 中 app_name 口径一致）。 */
    val appName: String
    /** 一句话定位 / 标语。 */
    val appTagline: String
    /** 主窗口首页标题。 */
    val homeTitle: String
    /** 打开文件（主 CTA）。 */
    val openFile: String
    /** 调整面板开关。 */
    val adjust: String
    /** 设置。 */
    val settings: String
    /** 关闭。 */
    val close: String
}

/** 简体中文文案（系统语言 zh* 时使用）。 */
object OpenCopyZh : OpenCopy {
    override val appName: String = "OpenStereo 开源2D转立体"
    override val appTagline: String = "本地照片与视频，端侧离线 2D 转立体"
    override val homeTitle: String = "媒体库"
    override val openFile: String = "打开文件"
    override val adjust: String = "调整"
    override val settings: String = "设置"
    override val close: String = "关闭"
}

/** English copy (default for non-Chinese system languages). */
object OpenCopyEn : OpenCopy {
    override val appName: String = "OpenStereo"
    override val appTagline: String = "Turn local photos and videos into stereo, fully on-device"
    override val homeTitle: String = "Library"
    override val openFile: String = "Open file"
    override val adjust: String = "Adjust"
    override val settings: String = "Settings"
    override val close: String = "Close"
}

/**
 * 按系统语言选择文案：语言标签以 `zh` 开头（zh-CN / zh-rCN / zh-TW …）走中文，
 * 其余走英文。[overrideLanguage] 非空时强制使用该语言（`zh` / `en` 前缀即可），
 * 供 JVM 测试与后续应用内切换使用。
 */
class OpenI18n(
    private val systemLanguage: String = Locale.getDefault().language,
    var overrideLanguage: String? = null,
) {
    /** 当前生效的语言标签（小写）。 */
    val language: String
        get() = (overrideLanguage ?: systemLanguage).lowercase(Locale.ROOT)

    /** 当前语言对应的文案表。 */
    val copy: OpenCopy
        get() = if (language.startsWith("zh")) OpenCopyZh else OpenCopyEn

    /** 返回一个强制指定语言的实例（不改变本实例）。 */
    fun withLanguage(languageTag: String): OpenI18n =
        OpenI18n(systemLanguage = systemLanguage, overrideLanguage = languageTag)
}
