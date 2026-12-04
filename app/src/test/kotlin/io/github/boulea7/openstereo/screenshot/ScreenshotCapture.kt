package io.github.boulea7.openstereo.screenshot

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream

/**
 * Roborazzi 截图录制共享助手（WP7）：把真实 Compose 树写到
 * `store.screens.dir`（recordStoreScreens 任务指向仓库 store/screens；
 * 普通 testDebugUnitTest 指向 app/build/store-screens），并读回 PNG IHDR
 * 断言尺寸非空、文件非空。与 LibraryScreenshotTest / PlayerScreenshotTest
 * 内联的同一已验证做法一致。
 */
object ScreenshotCapture {

    fun capture(fileName: String, content: @Composable () -> Unit) {
        val dir = File(System.getProperty("store.screens.dir") ?: "build/store-screens")
        dir.mkdirs()
        val out = File(dir, fileName)
        // roborazzi.test.record=true 由 Gradle Test 任务设置；captureRoboImage
        // 直接写到给定路径。
        captureRoboImage(out.absolutePath) { content() }

        assertTrue("screenshot was not written: ${out.absolutePath}", out.exists())
        assertTrue(
            "screenshot too small: ${out.absolutePath} (${out.length()}B)",
            out.length() > 20_000,
        )

        val (width, height) = readPngIhdrDimensions(out)
        assertTrue("PNG IHDR width must be non-empty for $fileName: $width", width > 0)
        assertTrue("PNG IHDR height must be non-empty for $fileName: $height", height > 0)
        println("SCREEN $fileName ${width}x${height} ${out.length()}B -> ${out.absolutePath}")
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
