package io.github.boulea7.openstereo.screenshot

import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WP7 设置 Subwindow + Legal 面板 Roborazzi 截图测试：渲染真实
 * [io.github.boulea7.openstereo.ui.settings.SettingsContent]（高对比 / 减动效
 * 开关、语言行、关于版本 0.1.0、GitHub 源码入口、隐私 / 许可行）与
 * [io.github.boulea7.openstereo.ui.legal.LegalScreen] 许可列表，产出：
 *
 *   real-settings-zh.png   设置主页中文（含版本行与源码按钮）
 *   real-settings-en.png  设置主页英文
 *   real-legal.png        许可与合规列表（四份随包许可标题）
 *
 * PNG 写到 `store.screens.dir`；录制后 Read 每张 PNG 做视觉 QA。
 */
@RunWith(RobolectricTestRunner::class)
class SettingsScreenshotTest {

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.SETTINGS_QUALIFIERS, application = Application::class)
    fun realSettingsChinese() {
        ScreenshotCapture.capture("real-settings-zh.png") {
            AdjustScreenshotFixtures.SettingsFrame(
                copy = AdjustScreenshotFixtures.zhCopy(),
                state = AdjustScreenshotFixtures.settingsZhState(),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.SETTINGS_QUALIFIERS, application = Application::class)
    fun realSettingsEnglish() {
        ScreenshotCapture.capture("real-settings-en.png") {
            AdjustScreenshotFixtures.SettingsFrame(
                copy = AdjustScreenshotFixtures.enCopy(),
                state = AdjustScreenshotFixtures.settingsEnState(),
            )
        }
    }

    @Test
    @Config(qualifiers = AdjustScreenshotFixtures.LEGAL_QUALIFIERS, application = Application::class)
    fun realLegalLicenseList() {
        ScreenshotCapture.capture("real-legal.png") {
            AdjustScreenshotFixtures.LegalFrame(copy = AdjustScreenshotFixtures.zhCopy())
        }
    }
}
