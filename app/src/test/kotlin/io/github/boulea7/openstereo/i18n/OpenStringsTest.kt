package io.github.boulea7.openstereo.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 中英键表齐全性与一致性守卫（WP3，仿 wordspace `WordSpaceStringsTest`）。
 *
 * 1. `OpenCopy` 接口声明的每个 `val` 成员都必须在 ZH / EN 两个对象中
 *    以 `override val <name> … =` 赋值（Kotlin 编译期也强制两语实现全部成员）；
 * 2. 带占位符的函数类型键在两语中参数名 / 占位 token 一致，且运行时返回非空、
 *    确实插入参数；所有字符串字面量不得为空；
 * 3. [OpenI18n] 按系统语言 zh* / 其他选择，override 与 withLanguage 接缝生效；
 * 4. WP3 任务书要求的全部键（蛇形键对应的 camelCase 属性）都在接口中落地，
 *    且 app_name 两语口径固定。
 */
class OpenStringsTest {

    private val source: String by lazy {
        val root = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .first { candidate ->
                File(candidate, "settings.gradle.kts").isFile &&
                    File(candidate, "gradle/libs.versions.toml").isFile
            }
        File(root, "app/src/main/kotlin/io/github/boulea7/openstereo/i18n/OpenStrings.kt")
            .readText(Charsets.UTF_8)
    }

    private val interfaceBlock: String by lazy {
        source.substringAfter("interface OpenCopy {").substringBefore("\n}")
    }

    private val zhBlock: String by lazy { blockBetween(ZH_MARKER) }
    private val enBlock: String by lazy { blockBetween(EN_MARKER) }

    private fun blockBetween(marker: String): String {
        val start = source.indexOf(marker)
        assertTrue("marker not found: $marker", start >= 0)
        val after = source.substring(start)
        val end = after.indexOf("\n}\n")
        return if (end < 0) after else after.substring(0, end + 2)
    }

    @Test
    fun everyCopyFieldIsAssignedInBothLocales() {
        val fieldNames = Regex("""^\s*val\s+([A-Za-z0-9_]+)\s*:""", RegexOption.MULTILINE)
            .findAll(interfaceBlock)
            .map { it.groupValues[1] }
            .toList()

        assertTrue("OpenCopy should declare the full v0.1 key table (>50 keys), got ${fieldNames.size}",
            fieldNames.size > 50)
        assertTrue("ZH block found", zhBlock.isNotBlank())
        assertTrue("EN block found", enBlock.isNotBlank())

        for (name in fieldNames) {
            val assignment = Regex("""(?m)^\s*override\s+val\s+${Regex.escape(name)}\b[^\n=]*=""")
            assertTrue("ZH must assign $name", assignment.containsMatchIn(zhBlock))
            assertTrue("EN must assign $name", assignment.containsMatchIn(enBlock))
        }
    }

    @Test
    fun parameterizedKeysKeepPlaceholderOrderAndReturnInterpolatedText() {
        // property name to the single lambda parameter name in both locales.
        val parameterized = mapOf(
            "resumeContinue" to "name",
            "muteDesc" to "state",
            "strengthDesc" to "percent",
            "strengthPercent" to "percent",
            "backendLabel" to "backend",
            "fpsLabel" to "fps",
            "swapDesc" to "state",
            "pairDesc" to "state",
        )

        for ((key, param) in parameterized) {
            val zhLine = assignmentLine(zhBlock, key)
            val enLine = assignmentLine(enBlock, key)
            assertTrue("ZH $key must declare lambda param $param", zhLine.contains("{ $param ->"))
            assertTrue("EN $key must declare lambda param $param", enLine.contains("{ $param ->"))
            val token = "\$$param"
            assertTrue("ZH $key must use placeholder $token", zhLine.contains(token))
            assertTrue("EN $key must use placeholder $token", enLine.contains(token))
        }

        // Runtime interpolation + non-empty output.
        assertEquals("继续上次：trip.mp4", OpenCopyZh.resumeContinue("trip.mp4"))
        assertEquals("Resume: trip.mp4", OpenCopyEn.resumeContinue("trip.mp4"))
        assertTrue(OpenCopyZh.muteDesc(OpenCopyZh.onState).contains(OpenCopyZh.onState))
        assertTrue(OpenCopyEn.muteDesc(OpenCopyEn.offState).contains(OpenCopyEn.offState))
        assertEquals("立体强度 45%：数值越大，左右眼视差越强", OpenCopyZh.strengthDesc(45))
        assertEquals("Stereo strength 45%: higher means stronger parallax", OpenCopyEn.strengthDesc(45))
        assertEquals("45%", OpenCopyZh.strengthPercent(45))
        assertEquals("45%", OpenCopyEn.strengthPercent(45))
        assertEquals("推理后端：GPU delegate", OpenCopyZh.backendLabel("GPU delegate"))
        assertEquals("Inference backend: XNNPACK CPU", OpenCopyEn.backendLabel("XNNPACK CPU"))
        assertEquals("转换 24 fps", OpenCopyZh.fpsLabel(24))
        assertEquals("Converting 30 fps", OpenCopyEn.fpsLabel(30))
        assertTrue(OpenCopyZh.swapDesc(OpenCopyZh.onState).contains("开"))
        assertTrue(OpenCopyEn.pairDesc(OpenCopyEn.offState).contains("Off"))

        // No empty string literals in either locale block.
        val literal = Regex(""""([^"]*)"""")
        listOf(zhBlock, enBlock).forEach { block ->
            literal.findAll(block).forEach { match ->
                assertTrue("copy literal must not be empty: ${match.value}", match.groupValues[1].isNotEmpty())
            }
        }
    }

    @Test
    fun i18nFollowsSystemLanguageAndHonorsOverride() {
        assertTrue(OpenI18n(systemLanguage = "zh-CN").copy is OpenCopyZh)
        assertTrue(OpenI18n(systemLanguage = "zh-rCN").copy is OpenCopyZh)
        assertTrue(OpenI18n(systemLanguage = "zh-TW").copy is OpenCopyZh)
        assertTrue(OpenI18n(systemLanguage = "en-US").copy is OpenCopyEn)
        assertTrue(OpenI18n(systemLanguage = "fr-FR").copy is OpenCopyEn)
        assertEquals("zh-cn", OpenI18n(systemLanguage = "zh-CN").language)

        val forced = OpenI18n(systemLanguage = "en-US", overrideLanguage = "zh")
        assertTrue(forced.copy is OpenCopyZh)
        assertEquals("zh", forced.language)

        val original = OpenI18n(systemLanguage = "en")
        val switched = original.withLanguage("zh-rCN")
        assertTrue(switched.copy is OpenCopyZh)
        // withLanguage returns a new instance; the original seam is unchanged.
        assertTrue(original.copy is OpenCopyEn)
        assertTrue(OpenI18n(systemLanguage = "zh", overrideLanguage = "en").copy is OpenCopyEn)
    }

    @Test
    fun specKeyTableAndAppNameContractAreLanded() {
        // WP3 任务书键表 → camelCase 属性全集。
        val requiredKeys = listOf(
            "appName", "appTagline", "homeTitle", "openFile", "openFileHint", "openDepthMap",
            "samplesTitle", "samplePhotoName", "samplePhotoMeta", "sampleMotionName",
            "sampleMotionMeta", "sampleSyncName", "sampleSyncMeta", "resumeContinue",
            "resumeReopen", "resumeDismiss", "uriExpired", "guideBody", "guideDismiss",
            "guideCloseDesc", "settings", "settingsDesc", "adjust", "openPlayerWindow",
            "closePlayerWindow", "closeDesc", "libraryEmptyTitle", "libraryEmptyBody",
            "playerTitle", "play", "pause", "mute", "unmute", "onState", "offState",
            "positionDesc", "playPauseDesc", "muteDesc", "close", "back", "shortcutHints",
            "strength", "strengthDesc", "strengthPercent", "presetComfort", "presetStandard",
            "presetStrong", "depthMode", "depthQuick", "depthModel", "depthMap",
            "preparingModel", "openingMedia", "modelUnavailable", "backendLabel", "fpsLabel",
            "compareOriginal", "restoreStereo", "swapEyes", "swapDesc", "pairPreview",
            "pairDesc", "mapPick", "mapReplace", "mapRemove", "mapAspect", "mapOnlyPhoto",
            "audioFailed", "audioInterrupted", "mediaUnreadable", "frameLimit",
            "highContrast", "reduceMotion", "languageRow", "about", "privacyRow",
            "thirdPartyRow", "legalTitle", "resumeCardTitle",
        )
        requiredKeys.forEach { key ->
            assertTrue("interface must declare $key", Regex("""val\s+$key\s*:""").containsMatchIn(interfaceBlock))
            assertTrue("ZH must implement $key", assignmentLine(zhBlock, key).isNotBlank())
            assertTrue("EN must implement $key", assignmentLine(enBlock, key).isNotBlank())
        }

        // 应用名口径固定（任务书）。
        assertTrue(zhBlock.contains("override val appName: String = \"OpenStereo 开源2D转立体\""))
        assertTrue(enBlock.contains("override val appName: String = \"OpenStereo\""))

        // 错误/提示关键成稿必须在两语表中（SPEC §6.6 原句口径）。
        assertTrue(zhBlock.contains("无法播放此音轨，画面将继续。"))
        assertTrue(zhBlock.contains("声音已被中断。可重新播放，或静音继续。"))
        assertTrue(zhBlock.contains("请选与照片宽高比相同的灰度图，近处为白色。"))
        assertTrue(zhBlock.contains("视频超过预览解码器帧上限，请选择更小分辨率的文件。"))
        assertTrue(enBlock.contains("This audio track could not be played; the video continues."))
        assertFalse(source.contains("import android."))
    }

    private fun assignmentLine(block: String, key: String): String {
        val regex = Regex("""(?m)^\s*override\s+val\s+${Regex.escape(key)}\b[^\n=]*=.*$""")
        return regex.find(block)?.value.orEmpty()
    }

    private companion object {
        const val ZH_MARKER = "object OpenCopyZh : OpenCopy {"
        const val EN_MARKER = "object OpenCopyEn : OpenCopy {"
    }
}
