package io.github.boulea7.openstereo.i18n

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP5 双语文案守卫（任务书 I18nUsageGuardTest）：
 *
 * 1. `app/src/main/kotlin` 下所有 Kotlin 源码中，CJK 字符只允许出现在
 *    [OpenStrings.kt]（双语键表）与注释里；任何其它主源码的字符串字面量 /
 *    代码中出现 CJK 都说明有用户可见文案绕过了双语表。扫描器是手写的
 *    词法小状态机（跳过行 / 块注释，保留字符串内容用于检测）。
 * 2. WP5 增补 / 锁定的 `settingsDesc` / `closeDesc` 键在 ZH / EN 两语都有
 *    非空实现（任务书要求增补并双语同步；WP3 已建键，这里锁定不回退），
 *    WP5 新增的隐私 / 法律 / 分组键同样双语齐全。
 */
class I18nUsageGuardTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private val mainKotlin: File = File(root, "app/src/main/kotlin")

    @Test
    fun cjkLiteralsLiveOnlyInOpenStringsOrComments() {
        val violations = mutableListOf<String>()
        mainKotlin.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            if (file.name == "OpenStrings.kt") return@forEach
            val code = stripComments(file.readText(Charsets.UTF_8))
            val cjkCount = code.count { isCjk(it) }
            if (cjkCount > 0) {
                val sample = code.filter { isCjk(it) }.take(5)
                violations += "${file.relativeTo(mainKotlin)}: $cjkCount CJK char(s) outside OpenStrings/comments ($sample)"
            }
        }
        assertTrue(
            "CJK user-visible literals must go through OpenCopy/OpenStrings:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun settingsAndCloseDescKeysAreBilingual() {
        val source = File(mainKotlin, "io/github/boulea7/openstereo/i18n/OpenStrings.kt")
            .readText(Charsets.UTF_8)
        val zh = source.substringAfter(ZH_MARKER)
        val en = source.substringAfter(EN_MARKER)

        listOf("settingsDesc", "closeDesc").forEach { key ->
            val zhLine = assignmentLine(zh, key)
            val enLine = assignmentLine(en, key)
            assertTrue("ZH $key must be assigned", zhLine.isNotBlank())
            assertTrue("EN $key must be assigned", enLine.isNotBlank())
            assertTrue("ZH $key must be a non-empty string", zhLine.contains("= \"") && !zhLine.contains("= \"\""))
            assertTrue("EN $key must be a non-empty string", enLine.contains("= \"") && !enLine.contains("= \"\""))
        }

        // WP5 新增面板键双语同步。
        listOf("settingsAppearance", "legalLicensesHeading", "privacyPanelBody", "privacyBackDesc").forEach { key ->
            assertTrue("ZH must implement $key", assignmentLine(zh, key).isNotBlank())
            assertTrue("EN must implement $key", assignmentLine(en, key).isNotBlank())
        }

        // 两语 settings/close 语义口径固定。
        assertTrue(zh.contains("override val settingsDesc: String = \"设置与调整面板\""))
        assertTrue(en.contains("override val settingsDesc: String = \"Settings and adjustments panel\""))
        assertTrue(zh.contains("override val closeDesc: String = \"关闭当前面板\""))
        assertTrue(en.contains("override val closeDesc: String = \"Close the current panel\""))
    }

    /** CJK 统一表意文字 + 中文标点 / 全角形式。 */
    private fun isCjk(ch: Char): Boolean =
        ch in '一'..'鿿' ||
            ch in '　'..'〿' ||
            ch in '＀'..'￯'

    /**
     * 把注释替换为等长空白（保留换行），字符串 / 字符字面量原样保留，
     * 这样注释里的 CJK 被移除，而字符串里的 CJK 会被 [isCjk] 检出。
     * 正确处理 Kotlin 嵌套块注释与字符串转义。
     */
    private fun stripComments(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        var inLineComment = false
        var blockDepth = 0
        var inString = false
        var inChar = false
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'

            if (inLineComment) {
                out.append(if (c == '\n') '\n' else ' ')
                if (c == '\n') inLineComment = false
                i++
                continue
            }
            if (blockDepth > 0) {
                if (c == '/' && next == '*') {
                    blockDepth++
                    out.append("  ")
                    i += 2
                    continue
                }
                if (c == '*' && next == '/') {
                    blockDepth--
                    out.append("  ")
                    i += 2
                    continue
                }
                out.append(if (c == '\n') '\n' else ' ')
                i++
                continue
            }
            if (inString) {
                out.append(c)
                if (c == '\\') {
                    // 保留转义对的下一个字符。
                    if (i + 1 < source.length) {
                        out.append(source[i + 1])
                        i += 2
                        continue
                    }
                } else if (c == '"') {
                    inString = false
                }
                i++
                continue
            }
            if (inChar) {
                out.append(c)
                if (c == '\\' && i + 1 < source.length) {
                    out.append(source[i + 1])
                    i += 2
                    continue
                }
                if (c == '\'') inChar = false
                i++
                continue
            }

            // 非注释 / 非字符串状态。
            if (c == '/' && next == '/') {
                inLineComment = true
                out.append("  ")
                i += 2
                continue
            }
            if (c == '/' && next == '*') {
                blockDepth = 1
                out.append("  ")
                i += 2
                continue
            }
            if (c == '"') {
                // 三引号原始字符串：按普通字符串处理（内容里的 // 不影响，
                // 因为我们只在非字符串状态识别注释定界符）。
                inString = true
                out.append(c)
                i++
                continue
            }
            if (c == '\'') {
                inChar = true
                out.append(c)
                i++
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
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
