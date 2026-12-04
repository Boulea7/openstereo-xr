package io.github.boulea7.openstereo.ui.legal

import io.github.boulea7.openstereo.i18n.OpenCopyEn
import io.github.boulea7.openstereo.i18n.OpenCopyZh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP7 法律资产守卫（任务书 LegalAssetsTest）：
 * [LegalScreen] 经 [AndroidAssetLegalLoader] 读取 `assets/model-licenses/`
 * 四份随包许可文本；这里断言四份文件真实存在、非空且包含各自许可标识，
 * [OpenLegalDocs] 清单与路径一一对应；隐私双语文案保留「无 INTERNET」口径。
 * 与 WP5 [LegalAssetsGuardTest] 互补：本类额外锁定文本内容标记与隐私键。
 */
class LegalAssetsTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private val assetsDir: File = File(root, "app/src/main/assets")

    @Test
    fun bundledLicenseTextsExistWithExpectedMarkers() {
        val expectedMarkers = mapOf(
            "ZipDepth-MIT.txt" to listOf("MIT License", "Fabio Tosi"),
            "MiDaS-MIT.txt" to listOf("MIT License", "Intel"),
            "EfficientNet-Apache-2.0.txt" to listOf("Apache License", "Version 2.0"),
            "LiteRT-NOTICES.txt" to listOf("Apache License", "NOTICE"),
            "ATTRIBUTION.txt" to listOf("MiDaS"),
        )

        assertEquals(expectedMarkers.size, OpenLegalDocs.DOCUMENTS.size)
        OpenLegalDocs.DOCUMENTS.forEach { doc ->
            val file = File(assetsDir, doc.assetPath)
            assertTrue("license asset missing: ${doc.assetPath}", file.isFile)
            val text = file.readText(Charsets.UTF_8)
            assertTrue("license asset empty: ${doc.assetPath}", text.length > 100)
            val markers = expectedMarkers[file.name]
            if (markers != null) {
                markers.forEach { marker ->
                    assertTrue("${file.name} must contain marker '$marker'", text.contains(marker))
                }
            }
        }
    }

    @Test
    fun legalDocPathsMatchAssetFiles() {
        val paths = OpenLegalDocs.DOCUMENTS.map { it.assetPath }.toSet()
        assertEquals(
            setOf(
                "model-licenses/ZipDepth-MIT.txt",
                "model-licenses/MiDaS-MIT.txt",
                "model-licenses/EfficientNet-Apache-2.0.txt",
                "model-licenses/LiteRT-NOTICES.txt",
                "model-licenses/ATTRIBUTION.txt",
            ),
            paths,
        )
        OpenLegalDocs.DOCUMENTS.forEach { doc ->
            assertTrue(File(root, "app/src/main/assets/${doc.assetPath}").isFile)
            assertTrue(doc.title.isNotBlank())
        }
    }

    @Test
    fun privacyCopyKeepsNoInternetPromiseInBothLanguages() {
        assertTrue(OpenCopyZh.privacyPanelBody.contains("INTERNET"))
        assertTrue(OpenCopyEn.privacyPanelBody.contains("INTERNET"))
        assertTrue(OpenCopyZh.privacyPanelBody.contains("SharedPreferences"))
        assertTrue(OpenCopyEn.privacyPanelBody.contains("SharedPreferences"))
        assertEquals("返回设置", OpenCopyZh.privacyBackDesc)
        assertEquals("Back to settings", OpenCopyEn.privacyBackDesc)
    }
}
