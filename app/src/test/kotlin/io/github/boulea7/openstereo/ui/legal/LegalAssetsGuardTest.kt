package io.github.boulea7.openstereo.ui.legal

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP5 法律面板资产守卫：[OpenLegalDocs] 列出的四份许可文本必须真实存在于
 * `app/src/main/assets/model-licenses/` 且非空——[AndroidAssetLegalLoader]
 * 运行时按这些路径读 APK assets；路径漂移会让 LegalScreen 显示空白。
 * 完整法律全文重排 / 截图在 WP10 补齐。
 */
class LegalAssetsGuardTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    @Test
    fun bundledLicenseDocumentsExistAndAreNonEmpty() {
        val assetsDir = File(root, "app/src/main/assets")
        assertTrue("assets dir must exist: ${assetsDir.absolutePath}", assetsDir.isDirectory)
        assertTrue("must list four license documents", OpenLegalDocs.DOCUMENTS.size >= 4)
        OpenLegalDocs.DOCUMENTS.forEach { doc ->
            val file = File(assetsDir, doc.assetPath)
            assertTrue("license asset missing: ${doc.assetPath}", file.isFile)
            assertTrue("license asset empty: ${doc.assetPath} (${file.length()}B)", file.length() > 100)
            assertTrue("license title must be non-blank", doc.title.isNotBlank())
        }
    }
}
