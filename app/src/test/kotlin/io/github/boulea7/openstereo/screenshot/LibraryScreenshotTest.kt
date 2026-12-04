package io.github.boulea7.openstereo.screenshot

import android.app.Application
import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream

/**
 * WP5 W1 库窗 Roborazzi 截图测试：在 Robolectric NATIVE 图形下渲染真实 Compose
 * 树（[io.github.boulea7.openstereo.ui.library.LibraryScreen] 与
 * [io.github.boulea7.openstereo.ui.settings.SettingsContent]），产出：
 *
 *   real-w1-library-zh.png      W1 常规库帧（中文）：品牌栏 + 全宽打开 CTA + 提示 + 三样张片两列
 *   real-w1-library-en.png      同帧英文
 *   real-w1-resume-guide-zh.png 恢复卡 + 首启引导同框（中文）
 *   real-w1-empty-error.png     空态 + media_unreadable 错误横幅
 *   real-w1-settings-zh.png     设置 Subwindow 主页（高对比/减动效开关、语言行、关于/隐私/许可）
 *
 * PNG 写到 `store.screens.dir`（recordStoreScreens 任务指向仓库 store/screens；
 * 普通 testDebugUnitTest 指向 app/build/store-screens）。每个用例用 ImageIO 读回
 * 并断言 IHDR 尺寸非空、文件非空；录制后由人工 / 工作流 Read 每张 PNG 做视觉 QA。
 */
@RunWith(RobolectricTestRunner::class)
class LibraryScreenshotTest {

    @Test
    @Config(qualifiers = OpenScreenFixtures.W1_QUALIFIERS, application = Application::class)
    fun realW1LibraryChinese() {
        val actions = OpenScreenFixtures.RecordingLibraryActions()
        capturePng("real-w1-library-zh.png") {
            OpenScreenFixtures.LibraryFrame(
                copy = OpenScreenFixtures.zhCopy(),
                state = OpenScreenFixtures.libraryState(),
                actions = actions.actions(),
            )
        }
        // 假 picker / actions 接线在渲染树中可被调用（这里只验证夹具装配）。
        assertTrue(actions.settingsOpens == 0)
    }

    @Test
    @Config(qualifiers = OpenScreenFixtures.W1_QUALIFIERS, application = Application::class)
    fun realW1LibraryEnglish() {
        capturePng("real-w1-library-en.png") {
            OpenScreenFixtures.LibraryFrame(
                copy = OpenScreenFixtures.enCopy(),
                state = OpenScreenFixtures.libraryState(),
                actions = OpenScreenFixtures.RecordingLibraryActions().actions(),
            )
        }
    }

    @Test
    @Config(qualifiers = OpenScreenFixtures.W1_TALL_QUALIFIERS, application = Application::class)
    fun realW1ResumeGuideChinese() {
        capturePng("real-w1-resume-guide-zh.png") {
            OpenScreenFixtures.LibraryFrame(
                copy = OpenScreenFixtures.zhCopy(),
                state = OpenScreenFixtures.resumeGuideState(),
                actions = OpenScreenFixtures.RecordingLibraryActions().actions(),
            )
        }
    }

    @Test
    @Config(qualifiers = OpenScreenFixtures.W1_TALL_QUALIFIERS, application = Application::class)
    fun realW1EmptyError() {
        capturePng("real-w1-empty-error.png") {
            OpenScreenFixtures.LibraryFrame(
                copy = OpenScreenFixtures.zhCopy(),
                state = OpenScreenFixtures.emptyErrorState(),
                actions = OpenScreenFixtures.RecordingLibraryActions().actions(),
            )
        }
    }

    @Test
    @Config(qualifiers = OpenScreenFixtures.SETTINGS_QUALIFIERS, application = Application::class)
    fun realW1SettingsChinese() {
        capturePng("real-w1-settings-zh.png") {
            OpenScreenFixtures.SettingsFrame(
                copy = OpenScreenFixtures.zhCopy(),
                state = OpenScreenFixtures.settingsState(),
            )
        }
    }

    private fun capturePng(fileName: String, content: @Composable () -> Unit) {
        val dir = File(System.getProperty("store.screens.dir") ?: "build/store-screens")
        dir.mkdirs()
        val out = File(dir, fileName)
        // roborazzi.test.record=true 由 Gradle Test 任务设置；captureRoboImage
        // 直接写到给定路径（与 wordspace StoreScreenScreenshotTest 同一已验证用法）。
        captureRoboImage(out.absolutePath) { content() }

        assertTrue("screenshot was not written: ${out.absolutePath}", out.exists())
        assertTrue("screenshot too small: ${out.absolutePath} (${out.length()}B)", out.length() > 20_000)

        // 直接解析 PNG IHDR 块读回宽高（任务书要求断言 IHDR 尺寸非空）。
        // 不使用 javax.imageio：Android 单元测试编译类路径以 android.jar 为
        // bootclasspath，不含 java.desktop 的 ImageIO；IHDR 字节解析与 wordspace
        // StoreScreenScreenshotTest 同一已验证做法，且不触发 Robolectric 的
        // BitmapFactory FileDescriptor 拦截。
        val (width, height) = readPngIhdrDimensions(out)
        assertTrue("PNG IHDR width must be non-empty for $fileName: $width", width > 0)
        assertTrue("PNG IHDR height must be non-empty for $fileName: $height", height > 0)
        println("W1_SCREEN $fileName ${width}x${height} ${out.length()}B -> ${out.absolutePath}")
    }

    /** Parses the PNG IHDR width/height (big-endian uint32 at bytes 16..23). */
    private fun readPngIhdrDimensions(png: File): Pair<Int, Int> {
        DataInputStream(FileInputStream(png)).use { input ->
            val signature = ByteArray(8)
            input.readFully(signature)
            check(
                signature.contentEquals(
                    byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
                ),
            ) { "not a PNG: ${png.absolutePath}" }
            input.readInt() // IHDR chunk length
            val type = ByteArray(4)
            input.readFully(type)
            check(type.contentEquals("IHDR".toByteArray())) { "missing IHDR: ${png.absolutePath}" }
            val width = input.readInt()
            val height = input.readInt()
            return width to height
        }
    }
}
