package io.github.boulea7.openstereo.screenshot

import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WP7 调整 Subwindow Roborazzi 截图测试：在 Robolectric NATIVE 图形下渲染
 * 真实的 [io.github.boulea7.openstereo.ui.player.AdjustContent] 树
 * （深度分段 / 模型状态行 / 强度滑块 / 三预设 / 对比 / 交换 / 对照开关 /
 * 图片深度图区），产出：
 *
 *   real-w2-adjust-zh.png                  常规调整帧（中文，QUICK 45%）
 *   real-w2-adjust-en.png                  同帧英文
 *   real-w2-adjust-model-preparing-zh.png  MODEL 档「正在准备立体画面…」
 *   real-w2-adjust-model-ready-zh.png      MODEL 就绪：后端 + 推理 ms 回执
 *   real-w2-adjust-model-unavailable-zh.png MODEL 段禁用 + model_unavailable
 *   real-w2-adjust-map-aspect-zh.png       map_aspect 错误条 + 深度图移除
 *   real-w2-adjust-high-contrast-zh.png    实底高对比面板 + 开关态
 *
 * PNG 写到 `store.screens.dir`；录制后由工作流 Read 每张 PNG 做视觉 QA
 * （无裁剪 / 无半切标签 / 无重叠 / 无黑边 / 中文标点不顶行）。
 */
@RunWith(RobolectricTestRunner::class)
class AdjustScreenshotTest {

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun videoConversionControlsShowConvergenceAndStabilization() {
        ScreenshotCapture.capture("real-w2-ai-video-zh.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.modelPreparingZhState().copy(isVideo = true),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun realW2AdjustChinese() {
        ScreenshotCapture.capture("real-w2-adjust-zh.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.adjustZhState(),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun realW2AdjustEnglish() {
        ScreenshotCapture.capture("real-w2-adjust-en.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.enCopy(),
                state = AdjustScreenshotFixtures.adjustEnState(),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun realW2AdjustModelPreparing() {
        ScreenshotCapture.capture("real-w2-adjust-model-preparing-zh.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.modelPreparingZhState(),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun realW2AdjustModelReady() {
        ScreenshotCapture.capture("real-w2-adjust-model-ready-zh.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.modelReadyZhState(),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun realW2AdjustModelUnavailable() {
        ScreenshotCapture.capture("real-w2-adjust-model-unavailable-zh.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.modelUnavailableZhState(),
                modelAvailable = false,
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun realW2AdjustMapAspect() {
        ScreenshotCapture.capture("real-w2-adjust-map-aspect-zh.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.mapAspectZhState(),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.ADJUST_QUALIFIERS, application = Application::class)
    fun realW2AdjustHighContrast() {
        ScreenshotCapture.capture("real-w2-adjust-high-contrast-zh.png") {
            AdjustScreenshotFixtures.AdjustFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.highContrastZhState(),
            )
        }
    }
}
