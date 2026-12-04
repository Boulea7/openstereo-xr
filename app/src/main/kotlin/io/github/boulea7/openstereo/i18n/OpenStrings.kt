package io.github.boulea7.openstereo.i18n

import java.util.Locale

/**
 * OpenStereo 运行时双语文案端口（WP3 完整键表）。
 *
 * 约定与 wordspace / photospace 一致：Android 资源只保留 `app_name`
 * （`res/values/strings.xml` 与 `values-zh-rCN/strings.xml`），
 * 所有用户可见文案走 [OpenCopy]，由 [OpenI18n] 按系统语言选择；
 * [OpenI18n.overrideLanguage] 是测试与未来应用内语言切换的接缝。
 *
 * 带占位符的键用函数类型表达，ZH/EN 两语的参数名与占位顺序必须一致
 * （由 `OpenStringsTest` 源码扫描 + 运行时断言锁定）。
 *
 * 键表覆盖 SPEC §6.6 / WP3 任务清单的全部文案：应用与导航、打开与样片、
 * 恢复卡与引导、播放控制与无障碍描述、强度/预设/深度模式、模型与性能回执、
 * 眼序/对照/深度图、音频与媒体错误、无障碍开关、关于/隐私/许可、快捷键。
 */
interface OpenCopy {
    // ---- 应用与首页 ----
    /** 应用名（中文为完整产品名，英文为品牌名；与 res app_name 口径一致）。 */
    val appName: String
    /** 一句话定位 / 标语。 */
    val appTagline: String
    /** 主窗口（媒体库）标题。 */
    val homeTitle: String
    /** 主 CTA：打开文件。 */
    val openFile: String
    /** 打开文件按钮的辅助提示。 */
    val openFileHint: String
    /** 打开外部深度图。 */
    val openDepthMap: String
    /** 内置样片分区标题。 */
    val samplesTitle: String
    val samplePhotoName: String
    val samplePhotoMeta: String
    val sampleMotionName: String
    val sampleMotionMeta: String
    val sampleSyncName: String
    val sampleSyncMeta: String
    /** 样片卡无障碍描述，参数为片名与 meta（两语分隔符不同）。 */
    val sampleCardDesc: (name: String, meta: String) -> String

    // ---- 最近恢复卡 ----
    /** 恢复卡标题。 */
    val resumeCardTitle: String
    /** 「继续上次：<name>」，参数为文件名。 */
    val resumeContinue: (name: String) -> String
    /** 重新打开最近记录。 */
    val resumeReopen: String
    /** 关闭恢复卡。 */
    val resumeDismiss: String
    /** URI 授权失效错误。 */
    val uriExpired: String

    // ---- 首启引导 ----
    val guideBody: String
    val guideDismiss: String
    /** 引导关闭按钮的 contentDescription。 */
    val guideCloseDesc: String

    // ---- 窗口与设置 ----
    val settings: String
    /** 设置/调整按钮的语义描述。 */
    val settingsDesc: String
    /** 调整面板开关（顶栏「调整」）。 */
    val adjust: String
    val openPlayerWindow: String
    val closePlayerWindow: String
    /** 关闭按钮的语义描述。 */
    val closeDesc: String

    // ---- 空态 ----
    val libraryEmptyTitle: String
    val libraryEmptyBody: String

    // ---- 播放窗口与控制 ----
    val playerTitle: String
    val play: String
    val pause: String
    val mute: String
    val unmute: String
    /** 开关态通用文案。 */
    val onState: String
    val offState: String
    /** 进度条 contentDescription。 */
    val positionDesc: String
    /** 播放/暂停按钮 contentDescription（静态语义，状态由图标/state 键补充）。 */
    val playPauseDesc: String
    /** 静音按钮 contentDescription，参数为当前开关态（[onState]/[offState]）。 */
    val muteDesc: (state: String) -> String
    val close: String
    val back: String
    /** 键盘快捷键提示行。 */
    val shortcutHints: String

    // ---- 强度与预设 ----
    val strength: String
    /** 强度说明，参数为百分比整数。 */
    val strengthDesc: (percent: Int) -> String
    /** 强度百分比数值（带 %），参数为百分比整数。 */
    val strengthPercent: (percent: Int) -> String
    val presetComfort: String
    val presetStandard: String
    val presetStrong: String

    // ---- 深度模式与模型回执 ----
    val depthMode: String
    val aiConversion: String
    val layout: String
    val layoutAuto: String
    val mono: String
    val sbs: String
    val halfSbs: String
    val topBottom: String
    val halfTopBottom: String
    val spatialPreview: String
    val convergence: String
    val temporalSmooth: String
    val modelStats: String
    val depthRate: String
    val warpTime: String
    val depthQuick: String
    val depthModel: String
    val depthMap: String
    val preparingModel: String
    val openingMedia: String
    val modelUnavailable: String
    /** 推理后端回执，参数为后端名。 */
    val backendLabel: (backend: String) -> String
    /** 转换帧率回执，参数为 fps 整数。 */
    val fpsLabel: (fps: Int) -> String

    // ---- 对照 / 眼序 / 左右对照 ----
    val compareOriginal: String
    val restoreStereo: String
    /** 调整面板「眼序与对照」分组标题（交换双眼 / 左右对照所在卡）。 */
    val eyeViewGroup: String
    val swapEyes: String
    /** 交换双眼开关语义描述，参数为当前开关态。 */
    val swapDesc: (state: String) -> String
    val pairPreview: String
    /** 左右对照开关语义描述，参数为当前开关态。 */
    val pairDesc: (state: String) -> String

    // ---- 外部深度图 ----
    val mapPick: String
    val mapReplace: String
    val mapRemove: String
    /** 宽高比 ±2% 校验失败文案。 */
    val mapAspect: String
    /** 视频不支持深度图的提示。 */
    val mapOnlyPhoto: String

    // ---- 音频与媒体错误 ----
    val audioFailed: String
    val audioInterrupted: String
    val mediaUnreadable: String
    val frameLimit: String

    // ---- 无障碍与关于 ----
    val highContrast: String
    val reduceMotion: String
    /** 设置 Subwindow 中外观 / 无障碍分组标题。 */
    val settingsAppearance: String
    val languageRow: String
    val about: String
    val privacyRow: String
    val thirdPartyRow: String
    val legalTitle: String
    /** 法律面板中随包许可文本列表的分区标题。 */
    val legalLicensesHeading: String
    /** 应用内隐私面板正文（与仓库 PRIVACY.md 的核心承诺同口径，不含发布占位符）。 */
    val privacyPanelBody: String
    /** 隐私面板返回按钮的语义描述。 */
    val privacyBackDesc: String

    // ---- WP7 模型回执 / 关于与源码 ----
    /** 模型单次推理耗时回执，参数为毫秒整数。 */
    val inferenceMsLabel: (ms: Long) -> String
    /** 关于行版本信息，参数为版本名（如 "0.1.0"）。 */
    val aboutVersionLine: (version: String) -> String
    /** 关于分组的 GitHub 源码入口（经浏览器 Intent；应用本身无 INTERNET 权限）。 */
    val sourceCode: String
}

/** 简体中文文案（系统语言 zh* 时使用）。 */
object OpenCopyZh : OpenCopy {
    override val appName: String = "OpenStereo 开源2D转立体"
    override val appTagline: String = "本地照片与视频，端侧离线 2D 转立体"
    override val homeTitle: String = "媒体库"
    override val openFile: String = "打开文件"
    override val openFileHint: String = "选择照片或视频；深度计算全部在这台头显上离线完成。"
    override val openDepthMap: String = "打开深度图"
    override val samplesTitle: String = "内置样片"
    override val samplePhotoName: String = "荒漠枯树"
    override val samplePhotoMeta: String = "1024×768 · 公共领域照片"
    override val sampleMotionName: String = "光影习作"
    override val sampleMotionMeta: String = "4 秒 · 480×270 · 原创无音轨"
    override val sampleSyncName: String = "声画同步"
    override val sampleSyncMeta: String = "4 秒 · 480×270 · 含声音标记"
    override val sampleCardDesc: (name: String, meta: String) -> String =
        { name, meta -> "$name，$meta" }

    override val resumeCardTitle: String = "继续观看"
    override val resumeContinue: (name: String) -> String = { name -> "继续上次：$name" }
    override val resumeReopen: String = "重新打开"
    override val resumeDismiss: String = "知道了"
    override val uriExpired: String = "上次文件的访问权限已失效。请用「打开文件」重新选择。"

    override val guideBody: String =
        "打开照片或视频，在放映窗的「调整」中开启 AI 2D 转立体。深度计算在头显本地完成。"
    override val guideDismiss: String = "不再提示"
    override val guideCloseDesc: String = "关闭引导"

    override val settings: String = "设置"
    override val settingsDesc: String = "设置与调整面板"
    override val adjust: String = "调整"
    override val openPlayerWindow: String = "打开播放窗口"
    override val closePlayerWindow: String = "关闭播放窗口"
    override val closeDesc: String = "关闭当前面板"

    override val libraryEmptyTitle: String = "还没有打开的媒体"
    override val libraryEmptyBody: String = "点「打开文件」选择照片或视频，也可以先试试下面的内置样片。"

    override val playerTitle: String = "立体放映"
    override val play: String = "播放"
    override val pause: String = "暂停"
    override val mute: String = "静音"
    override val unmute: String = "取消静音"
    override val onState: String = "开"
    override val offState: String = "关"
    override val positionDesc: String = "播放位置"
    override val playPauseDesc: String = "播放或暂停"
    override val muteDesc: (state: String) -> String = { state -> "静音开关，当前：$state" }
    override val close: String = "关闭"
    override val back: String = "返回"
    override val shortcutHints: String =
        "键盘：空格 播放/暂停 · ←/→ 快退/快进 5 秒 · Shift+方向 15 秒 · M 静音 · Esc 关闭面板"

    override val strength: String = "立体强度"
    override val strengthDesc: (percent: Int) -> String = { percent -> "立体强度 $percent%：数值越大，左右眼视差越强" }
    override val strengthPercent: (percent: Int) -> String = { percent -> "$percent%" }
    override val presetComfort: String = "舒适 30%"
    override val presetStandard: String = "标准 45%"
    override val presetStrong: String = "强烈 80%"

    override val depthMode: String = "深度模式"
    override val aiConversion: String = "AI 2D 转立体"
    override val layout: String = "片源布局"
    override val layoutAuto: String = "自动"
    override val mono: String = "原始 2D"
    override val sbs: String = "左右并排"
    override val halfSbs: String = "半宽左右"
    override val topBottom: String = "上下排列"
    override val halfTopBottom: String = "半高上下"
    override val spatialPreview: String = "空间片源 · 平面预览"
    override val convergence: String = "零视差平面"
    override val temporalSmooth: String = "视频深度防闪烁"
    override val modelStats: String = "模型推理"
    override val depthRate: String = "估深帧率"
    override val warpTime: String = "双眼合成"
    override val depthQuick: String = "快速估深"
    override val depthModel: String = "端侧模型"
    override val depthMap: String = "深度图"
    override val preparingModel: String = "正在准备立体画面…"
    override val openingMedia: String = "正在读取画面…"
    override val modelUnavailable: String = "模型不可用，已切换到快速估深。"
    override val backendLabel: (backend: String) -> String = { backend -> "推理后端：$backend" }
    override val fpsLabel: (fps: Int) -> String = { fps -> "转换 $fps fps" }

    override val compareOriginal: String = "对比原图"
    override val restoreStereo: String = "恢复立体"
    override val eyeViewGroup: String = "眼序与对照"
    override val swapEyes: String = "交换双眼"
    override val swapDesc: (state: String) -> String = { state -> "交换左右眼画面，当前：$state" }
    override val pairPreview: String = "左右对照"
    override val pairDesc: (state: String) -> String = { state -> "用平面左右并排画面检查，当前：$state" }

    override val mapPick: String = "选择深度图"
    override val mapReplace: String = "更换深度图"
    override val mapRemove: String = "移除深度图"
    override val mapAspect: String = "请选与照片宽高比相同的灰度图，近处为白色。"
    override val mapOnlyPhoto: String = "深度图仅适用于图片"

    override val audioFailed: String = "无法播放此音轨，画面将继续。"
    override val audioInterrupted: String = "声音已被中断。可重新播放，或静音继续。"
    override val mediaUnreadable: String = "无法打开此文件。请选择可读取的照片或系统支持的视频。"
    override val frameLimit: String = "视频超过预览解码器帧上限，请选择更小分辨率的文件。"

    override val highContrast: String = "实底高对比面板"
    override val reduceMotion: String = "减少动效"
    override val settingsAppearance: String = "外观与无障碍"
    override val languageRow: String = "语言：跟随系统（中文 / English）"
    override val about: String = "关于 OpenStereo"
    override val privacyRow: String = "隐私政策"
    override val thirdPartyRow: String = "第三方许可"
    override val legalTitle: String = "许可与合规"
    override val legalLicensesHeading: String = "随包模型与组件许可"
    override val privacyPanelBody: String =
        "OpenStereo 完全离线、免费、开源（MIT）。\n\n" +
            "· 不声明 INTERNET 权限，Manifest 不含任何 uses-permission，应用在系统层面无法访问网络；\n" +
            "· 没有账号、登录、统计 SDK、广告 SDK 或崩溃上报；\n" +
            "· 你选择的照片与视频、深度估计与 DIBR 立体合成全部在设备本地完成，媒体不会离开头显；\n" +
            "· 最近播放位置和各文件的布局、转换开关及深度设置保存在应用私有 SharedPreferences，allowBackup=false；\n" +
            "· 通过系统文件选择器或「打开方式」当场授权单个文档，可在系统设置中清除数据或卸载以撤销全部授权。\n\n" +
            "完整隐私政策见仓库 PRIVACY.md。"
    override val privacyBackDesc: String = "返回设置"

    override val inferenceMsLabel: (ms: Long) -> String = { ms -> "单次推理 $ms ms" }
    override val aboutVersionLine: (version: String) -> String =
        { version -> "版本 $version · MIT 开源" }
    override val sourceCode: String = "查看源代码（GitHub）"
}

/** English copy (default for non-Chinese system languages). */
object OpenCopyEn : OpenCopy {
    override val appName: String = "OpenStereo"
    override val appTagline: String = "Turn local photos and videos into stereo, fully on-device"
    override val homeTitle: String = "Library"
    override val openFile: String = "Open file"
    override val openFileHint: String = "Choose a photo or video; all depth processing stays offline on this headset."
    override val openDepthMap: String = "Open depth map"
    override val samplesTitle: String = "Built-in samples"
    override val samplePhotoName: String = "Dead mesquite"
    override val samplePhotoMeta: String = "1024×768 · Public domain photo"
    override val sampleMotionName: String = "Light study"
    override val sampleMotionMeta: String = "4 s · 480×270 · Original, no audio"
    override val sampleSyncName: String = "Sound & motion"
    override val sampleSyncMeta: String = "4 s · 480×270 · With sound markers"
    override val sampleCardDesc: (name: String, meta: String) -> String =
        { name, meta -> "$name, $meta" }

    override val resumeCardTitle: String = "Continue watching"
    override val resumeContinue: (name: String) -> String = { name -> "Resume: $name" }
    override val resumeReopen: String = "Reopen"
    override val resumeDismiss: String = "Dismiss"
    override val uriExpired: String = "Access to the last file expired. Choose it again with Open file."

    override val guideBody: String =
        "Pick a local photo or video. All depth computation runs offline on the headset — " +
            "put on the headset to see the stereo pair."
    override val guideDismiss: String = "Got it"
    override val guideCloseDesc: String = "Dismiss guide"

    override val settings: String = "Settings"
    override val settingsDesc: String = "Settings and adjustments panel"
    override val adjust: String = "Adjust"
    override val openPlayerWindow: String = "Open player window"
    override val closePlayerWindow: String = "Close player window"
    override val closeDesc: String = "Close the current panel"

    override val libraryEmptyTitle: String = "No media open yet"
    override val libraryEmptyBody: String = "Tap Open file to choose a photo or video, or try a built-in sample below."

    override val playerTitle: String = "Stereo player"
    override val play: String = "Play"
    override val pause: String = "Pause"
    override val mute: String = "Mute"
    override val unmute: String = "Unmute"
    override val onState: String = "On"
    override val offState: String = "Off"
    override val positionDesc: String = "Playback position"
    override val playPauseDesc: String = "Play or pause"
    override val muteDesc: (state: String) -> String = { state -> "Mute toggle, currently: $state" }
    override val close: String = "Close"
    override val back: String = "Back"
    override val shortcutHints: String =
        "Keyboard: Space play/pause · ←/→ seek 5 s · Shift+arrows 15 s · M mute · Esc close panel"

    override val strength: String = "Stereo strength"
    override val strengthDesc: (percent: Int) -> String = { percent -> "Stereo strength $percent%: higher means stronger parallax" }
    override val strengthPercent: (percent: Int) -> String = { percent -> "$percent%" }
    override val presetComfort: String = "Comfort 30%"
    override val presetStandard: String = "Standard 45%"
    override val presetStrong: String = "Strong 80%"

    override val depthMode: String = "Depth mode"
    override val aiConversion: String = "AI 2D to stereo"
    override val layout: String = "Source layout"
    override val layoutAuto: String = "Auto"
    override val mono: String = "Original 2D"
    override val sbs: String = "Side by side"
    override val halfSbs: String = "Half-width SBS"
    override val topBottom: String = "Top / bottom"
    override val halfTopBottom: String = "Half-height top / bottom"
    override val spatialPreview: String = "Spatial source · flat preview"
    override val convergence: String = "Convergence"
    override val temporalSmooth: String = "Stabilize video depth"
    override val modelStats: String = "Inference"
    override val depthRate: String = "Depth rate"
    override val warpTime: String = "Stereo warp"
    override val depthQuick: String = "Quick depth"
    override val depthModel: String = "On-device model"
    override val depthMap: String = "Depth map"
    override val preparingModel: String = "Preparing the stereo view…"
    override val openingMedia: String = "Opening media…"
    override val modelUnavailable: String = "Model unavailable; switched to quick depth."
    override val backendLabel: (backend: String) -> String = { backend -> "Inference backend: $backend" }
    override val fpsLabel: (fps: Int) -> String = { fps -> "Converting $fps fps" }

    override val compareOriginal: String = "Compare original"
    override val restoreStereo: String = "Restore stereo"
    override val eyeViewGroup: String = "Eye order & preview"
    override val swapEyes: String = "Swap eyes"
    override val swapDesc: (state: String) -> String = { state -> "Swap left and right eyes, currently: $state" }
    override val pairPreview: String = "Side-by-side preview"
    override val pairDesc: (state: String) -> String = { state -> "Inspect the flat side-by-side pair, currently: $state" }

    override val mapPick: String = "Choose depth map"
    override val mapReplace: String = "Replace depth map"
    override val mapRemove: String = "Remove depth map"
    override val mapAspect: String =
        "Choose a grayscale depth map with the same aspect ratio as the photo; near objects are white."
    override val mapOnlyPhoto: String = "Depth maps are available for photos only"

    override val audioFailed: String = "This audio track could not be played; the video continues."
    override val audioInterrupted: String = "Audio was interrupted. Play again, or continue muted."
    override val mediaUnreadable: String =
        "Could not open this file. Choose a readable photo or a video supported by the system."
    override val frameLimit: String =
        "The video exceeds the preview decoder frame limit; choose a smaller-resolution file."

    override val highContrast: String = "Solid high-contrast panels"
    override val reduceMotion: String = "Reduce motion"
    override val settingsAppearance: String = "Appearance & accessibility"
    override val languageRow: String = "Language: follow system (中文 / English)"
    override val about: String = "About OpenStereo"
    override val privacyRow: String = "Privacy policy"
    override val thirdPartyRow: String = "Third-party licenses"
    override val legalTitle: String = "Licenses & legal"
    override val legalLicensesHeading: String = "Bundled model & component licenses"
    override val privacyPanelBody: String =
        "OpenStereo is fully offline, free and open source (MIT).\n\n" +
            "· It declares no INTERNET permission and the Manifest contains no uses-permission, so the app cannot reach the network at the system level;\n" +
            "· There are no accounts, sign-in, analytics SDKs, ad SDKs or crash reporting;\n" +
            "· The photos and videos you choose, depth estimation and DIBR stereo compositing all run on-device; media never leaves the headset;\n" +
            "· The last playback position and per-file layout, conversion and depth settings are stored in app-private SharedPreferences, with allowBackup=false;\n" +
            "· The system file picker or Open-with grants access to one document at a time; clear app data or uninstall to revoke every grant.\n\n" +
            "The full privacy policy is in PRIVACY.md in the repository."
    override val privacyBackDesc: String = "Back to settings"

    override val inferenceMsLabel: (ms: Long) -> String = { ms -> "Last inference $ms ms" }
    override val aboutVersionLine: (version: String) -> String =
        { version -> "Version $version · MIT licensed" }
    override val sourceCode: String = "Source code (GitHub)"
}

/**
 * 按系统语言选择文案：语言标签以 `zh` 开头（zh-CN / zh-rCN / zh-TW …）走中文，
 * 其余走英文。[overrideLanguage] 非空时强制使用该语言（`zh` / `en` 前缀即可），
 * 供 JVM 测试与后续应用内语言切换使用。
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
