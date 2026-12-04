package io.github.boulea7.openstereo.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 文件选择接缝（WP5）：W1 主 CTA 经 [LocalOpenPicker] 调用宿主 Activity 的
 * SAF launcher（[io.github.boulea7.openstereo.platform.OpenActivity.pickMedia]
 * / `pickDepth`）。Compose 层不直接持有 Activity；截图 / JVM 测试注入假实现。
 */
interface OpenPicker {
    /** 选择照片或视频（SAF 的 image 与 video MIME 通配）。 */
    fun pickMedia()

    /** 选择外部灰度深度图（SAF 的 image MIME 通配）。 */
    fun pickDepth()
}

/** 生产环境在 [io.github.boulea7.openstereo.ui.library.OpenLibraryWindow] 中提供。 */
val LocalOpenPicker = staticCompositionLocalOf<OpenPicker> {
    // 仅在未提供宿主的纯预览 / 测试树中出现；真实窗口图始终由 OpenLibraryWindow 提供。
    NoopOpenPicker
}

object NoopOpenPicker : OpenPicker {
    override fun pickMedia() = Unit
    override fun pickDepth() = Unit
}

/**
 * 触觉反馈接缝：v0.1 不申请 VIBRATE 权限（Manifest 零权限契约），生产默认
 * [NoopOpenHaptics]；接口保留给后续经系统能力 / 手柄触觉的增强，截图注入同一 Noop。
 */
interface OpenHaptics {
    /** 普通点选确认（卡片 / 按钮）。 */
    fun tap()

    /** 重要动作确认（打开 / 恢复）。 */
    fun confirm()
}

val LocalOpenHaptics = staticCompositionLocalOf<OpenHaptics> { NoopOpenHaptics }

object NoopOpenHaptics : OpenHaptics {
    override fun tap() = Unit
    override fun confirm() = Unit
}
