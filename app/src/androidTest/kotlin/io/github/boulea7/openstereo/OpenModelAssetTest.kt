package io.github.boulea7.openstereo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

/**
 * MiDaS 模型资产与许可台账守卫（WP4，SPEC §9.2 / 任务书）。
 *
 * 固定权重 `midas_small_256_fp16.tflite`：长度 33,507,904 字节、
 * SHA-256 `bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca`。
 * 权重不入库，由 `tools/prepare_model.py` 在构建期 staged 到 assets
 * （Gradle preBuild 接线在后续包）；本测试在模型 staged 后的设备/CI 上运行。
 * WP4 阶段只要求 androidTest 源码编译通过。
 */
@RunWith(AndroidJUnit4::class)
class OpenModelAssetTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun pinnedMidasModelLengthAndSha256MatchLedger() {
        val assetName = "midas_small_256_fp16.tflite"
        val expectedSha = "bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca"

        val fd = context.assets.openFd(assetName)
        try {
            assertEquals("pinned MiDaS FP16 size", 33_507_904L, fd.length)
        } finally {
            fd.close()
        }

        val digest = MessageDigest.getInstance("SHA-256")
        context.assets.open(assetName).use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actualSha = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        assertEquals("pinned MiDaS SHA-256", expectedSha, actualSha)
    }

    @Test
    fun allModelLicenseTextsArePackaged() {
        listOf(
            "model-licenses/ZipDepth-MIT.txt",
            "model-licenses/MiDaS-MIT.txt",
            "model-licenses/EfficientNet-Apache-2.0.txt",
            "model-licenses/LiteRT-NOTICES.txt",
            "model-licenses/ATTRIBUTION.txt",
        ).forEach { name ->
            val bytes = context.assets.open(name).use { it.readBytes() }
            assertTrue("license asset must be non-empty: $name", bytes.isNotEmpty())
        }
    }
}
