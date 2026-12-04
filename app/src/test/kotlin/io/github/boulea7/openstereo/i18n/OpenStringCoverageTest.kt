package io.github.boulea7.openstereo.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP7 键表 ↔ UI 引用覆盖守卫（任务书 OpenStringCoverageTest）。
 *
 * 1. 扫描 `app/src/main/kotlin/.../ui` 下所有 `copy.<key>` 引用，每个键都必须
 *    在 [OpenCopy] 接口声明且在 ZH / EN 两个文案对象中 override（编译期已强制
 *    两语实现，这里额外锁定「UI 引用的键不漂移」）；
 * 2. WP7 调整 / 设置子窗使用的全部键必须真实出现在新 UI 源码中（键表不是死表）；
 * 3. WP7 新增的模型回执 / 关于 / 源码键在两语表中非空。
 */
class OpenStringCoverageTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private val mainKotlin: File = File(root, "app/src/main/kotlin/io/github/boulea7/openstereo")
    private val stringsSource: String = File(mainKotlin, "i18n/OpenStrings.kt").readText(Charsets.UTF_8)
    private val interfaceBlock: String =
        stringsSource.substringAfter("interface OpenCopy {").substringBefore("\n}")
    private val zhBlock: String = stringsSource.substringAfter("object OpenCopyZh : OpenCopy {")
    private val enBlock: String = stringsSource.substringAfter("object OpenCopyEn : OpenCopy {")

    private fun declaredKeys(): Set<String> =
        Regex("""^\s*val\s+([A-Za-z0-9_]+)\s*:""", RegexOption.MULTILINE)
            .findAll(interfaceBlock)
            .map { it.groupValues[1] }
            .toSet()

    private fun uiSources(): List<File> =
        File(mainKotlin, "ui").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun everyCopyReferenceInUiResolvesToBilingualKey() {
        val keys = declaredKeys()
        val referenced = sortedSetOf<String>()
        uiSources().forEach { file ->
            Regex("""\bcopy\.([A-Za-z0-9_]+)""").findAll(file.readText(Charsets.UTF_8))
                .forEach { match -> referenced.add(match.groupValues[1]) }
        }

        assertTrue("UI must reference copy keys", referenced.size >= 30)
        referenced.forEach { key ->
            assertTrue("UI references copy.$key but OpenCopy does not declare it", key in keys)
            val zhAssignment = Regex("""(?m)^\s*override\s+val\s+${Regex.escape(key)}\b""")
                .containsMatchIn(zhBlock)
            val enAssignment = Regex("""(?m)^\s*override\s+val\s+${Regex.escape(key)}\b""")
                .containsMatchIn(enBlock)
            assertTrue("ZH must implement copy.$key", zhAssignment)
            assertTrue("EN must implement copy.$key", enAssignment)
        }
    }

    @Test
    fun wp7AdjustAndSettingsKeysAreReferencedByNewScreens() {
        val adjust = File(mainKotlin, "ui/player/AdjustSubwindow.kt").readText(Charsets.UTF_8)
        val settings = File(mainKotlin, "ui/settings/SettingsSubwindow.kt").readText(Charsets.UTF_8)
        val errorMapping = File(mainKotlin, "ui/OpenErrorMapping.kt").readText(Charsets.UTF_8)

        val adjustKeys = listOf(
            "adjust", "closeDesc", "depthMode", "depthQuick", "depthModel",
            "preparingModel", "backendLabel", "inferenceMsLabel", "modelUnavailable",
            "strength", "strengthPercent", "presetComfort", "presetStandard", "presetStrong",
            "compareOriginal", "restoreStereo", "eyeViewGroup", "swapEyes", "swapDesc",
            "pairPreview", "pairDesc", "depthMap", "mapPick", "mapReplace",
            "mapRemove", "mapOnlyPhoto", "onState", "offState",
        )
        adjustKeys.forEach { key ->
            assertTrue("AdjustSubwindow must reference copy.$key", adjust.contains("copy.$key"))
        }

        val settingsKeys = listOf(
            "settings", "closeDesc", "settingsAppearance", "highContrast", "reduceMotion",
            "languageRow", "aboutVersionLine", "sourceCode", "about", "legalTitle",
            "privacyRow", "thirdPartyRow",
        )
        settingsKeys.forEach { key ->
            assertTrue("SettingsSubwindow must reference copy.$key", settings.contains("copy.$key"))
        }
        // copy.back 由 LegalScreen / PrivacyPanel 等子面板引用（通用扫描已覆盖）。
        assertTrue(
            "LegalScreen must reference copy.back",
            File(mainKotlin, "ui/legal/LegalScreen.kt").readText(Charsets.UTF_8).contains("copy.back"),
        )

        // 错误蛇形键 → 双语文案映射覆盖 WP7 两个新回退键。
        assertTrue(errorMapping.contains("OpenStereoController.ERR_MODEL_UNAVAILABLE -> copy.modelUnavailable"))
        assertTrue(errorMapping.contains("OpenStereoController.ERR_MAP_ASPECT -> copy.mapAspect"))
    }

    @Test
    fun wp7NewKeysAreNonEmptyInBothLocales() {
        listOf("inferenceMsLabel", "aboutVersionLine", "sourceCode").forEach { key ->
            val zhAssigned = Regex("""(?m)^\s*override\s+val\s+$key\b""").containsMatchIn(zhBlock)
            val enAssigned = Regex("""(?m)^\s*override\s+val\s+$key\b""").containsMatchIn(enBlock)
            assertTrue("ZH must implement $key", zhAssigned)
            assertTrue("EN must implement $key", enAssigned)
        }

        // 运行时插值 / 非空锁定（aboutVersionLine 的字符串字面量在续行）。
        assertEquals("单次推理 108 ms", OpenCopyZh.inferenceMsLabel(108L))
        assertEquals("Last inference 42 ms", OpenCopyEn.inferenceMsLabel(42L))
        assertTrue(OpenCopyZh.aboutVersionLine("0.1.0").contains("0.1.0"))
        assertTrue(OpenCopyEn.aboutVersionLine("0.1.0").contains("0.1.0"))
        assertTrue(OpenCopyZh.sourceCode.isNotBlank() && OpenCopyEn.sourceCode.isNotBlank())
        assertTrue(OpenCopyZh.sourceCode.contains("GitHub"))
        assertTrue(OpenCopyEn.sourceCode.contains("GitHub"))
    }
}
