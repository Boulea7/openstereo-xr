package io.github.boulea7.openstereo.screenshot

import android.app.Application
import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream

/**
 * WP6 W2 放映窗 Roborazzi 截图测试：在 Robolectric NATIVE 图形下渲染真实
 * Compose 树（[io.github.boulea7.openstereo.ui.player.PlayerScreenContent]），
 * 位图为夹具自制 SBS 像素对（走 previewPair 普通 Image 路径；PICO
 * StereoImage 分眼路径属真机验收），产出：
 *
 *   real-w2-player-zh.png     常规播放帧（中文）：顶栏角标 + 风景 SBS 舞台 + 播放条 + 快捷键
 *   real-w2-player-en.png     同帧英文
 *   real-w2-bar-drag.png      播放条拖拽中：时间气泡 01:14 + 拇指 62%（不提交）
 *   real-w2-audio-banner.png  audio_interrupted 错误横幅 + 静音钮
 *   real-w2-pair.png          高对比棋盘 SBS 左右对照帧
 *
 * PNG 写到 `store.screens.dir`（recordStoreScreens 任务指向仓库 store/screens；
 * 普通 testDebugUnitTest 指向 app/build/store-screens）。读回 IHDR 断言
 * 1180x860dp @xhdpi = 2360x1720；录制后由工作流 Read 每张 PNG 做视觉 QA。
 */
@RunWith(RobolectricTestRunner::class)
class PlayerScreenshotTest {

    @Test
    @Config(qualifiers = PlayerScreenFixtures.W2_QUALIFIERS, application = Application::class)
    fun realW2PlayerChinese() {
        capturePng("real-w2-player-zh.png") {
            PlayerScreenFixtures.PlayerFrame(
                copy = PlayerScreenFixtures.zhCopy(),
                state = PlayerScreenFixtures.playerQuickZh(),
                bitmap = PlayerScreenFixtures.sceneSbsBitmap(),
            )
        }
    }

    @Test
    @Config(qualifiers = PlayerScreenFixtures.W2_QUALIFIERS, application = Application::class)
    fun realW2PlayerEnglish() {
        capturePng("real-w2-player-en.png") {
            PlayerScreenFixtures.PlayerFrame(
                copy = PlayerScreenFixtures.enCopy(),
                state = PlayerScreenFixtures.playerQuickEn(),
                bitmap = PlayerScreenFixtures.sceneSbsBitmap(),
            )
        }
    }

    @Test
    @Config(qualifiers = PlayerScreenFixtures.W2_QUALIFIERS, application = Application::class)
    fun realW2BarDragging() {
        capturePng("real-w2-bar-drag.png") {
            PlayerScreenFixtures.PlayerFrame(
                copy = PlayerScreenFixtures.zhCopy(),
                state = PlayerScreenFixtures.barDragState(),
                bitmap = PlayerScreenFixtures.sceneSbsBitmap(),
                initialDragRatio = 0.62f,
            )
        }
    }

    @Test
    @Config(qualifiers = PlayerScreenFixtures.W2_QUALIFIERS, application = Application::class)
    fun realW2AudioInterruptedBanner() {
        capturePng("real-w2-audio-banner.png") {
            PlayerScreenFixtures.PlayerFrame(
                copy = PlayerScreenFixtures.zhCopy(),
                state = PlayerScreenFixtures.audioInterruptedState(),
                bitmap = PlayerScreenFixtures.sceneSbsBitmap(),
            )
        }
    }

    @Test
    @Config(qualifiers = PlayerScreenFixtures.W2_QUALIFIERS, application = Application::class)
    fun realW2PairPreview() {
        capturePng("real-w2-pair.png") {
            PlayerScreenFixtures.PlayerFrame(
                copy = PlayerScreenFixtures.zhCopy(),
                state = PlayerScreenFixtures.pairPreviewState(),
                bitmap = PlayerScreenFixtures.pairCheckBitmap(),
            )
        }
    }

    private fun capturePng(fileName: String, content: @Composable () -> Unit) {
        val dir = File(System.getProperty("store.screens.dir") ?: "build/store-screens")
        dir.mkdirs()
        val out = File(dir, fileName)
        // roborazzi.test.record=true 由 Gradle Test 任务设置；captureRoboImage
        // 直接写到给定路径（与 LibraryScreenshotTest 同一已验证用法）。
        captureRoboImage(out.absolutePath) { content() }

        assertTrue("screenshot was not written: ${out.absolutePath}", out.exists())
        assertTrue("screenshot too small: ${out.absolutePath} (${out.length()}B)", out.length() > 20_000)

        val (width, height) = readPngIhdrDimensions(out)
        assertEquals(
            "PNG width must be ${PlayerScreenFixtures.W2_PNG_WIDTH} for $fileName",
            PlayerScreenFixtures.W2_PNG_WIDTH,
            width,
        )
        assertEquals(
            "PNG height must be ${PlayerScreenFixtures.W2_PNG_HEIGHT} for $fileName",
            PlayerScreenFixtures.W2_PNG_HEIGHT,
            height,
        )
        println("W2_SCREEN $fileName ${width}x${height} ${out.length()}B -> ${out.absolutePath}")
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
