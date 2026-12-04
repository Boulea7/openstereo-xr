package io.github.boulea7.openstereo.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP5 UI 契约源码守卫（任务书 UiContractGuardTest）：
 *
 * 1. 白玻璃组件库的尺寸 / 热区契约写死在源码里：主按钮 64dp minSize +
 *    openHitTarget + Ink1 深面奶白字；图标按钮 64dp 视觉 + openHitTarget（≥60）
 *    且 contentDescription 必填；分段选项高 ≥60；SwitchRow / SliderRow 行高 ≥62。
 * 2. 所有 `OpenIconButton(` 调用点（含组件库内的声明）的参数表都带
 *    `contentDescription`——图标按钮没有文字标签，语义描述不可缺。
 *
 * 这是纯 JVM 源码扫描，不依赖 Robolectric / 设备；空间 lint 的 SP-ERG-001
 * 另在 CI 对 PICO 控件调用做 <60dp 扫描，两者互补。
 */
class UiContractGuardTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private val mainKotlin: File = File(root, "app/src/main/kotlin/io/github/boulea7/openstereo")

    private fun read(relative: String): String = File(mainKotlin, relative).readText(Charsets.UTF_8)

    @Test
    fun kitDeclaresErgonomicSizesAndContrast() {
        val kit = read("ui/components/OpenUiKit.kt")

        // OpenPrimaryButton：PrimaryFill 深青蓝面 + Paper2 奶白字 + 64dp 最小高度 + 60dp 热区。
        assertTrue("OpenPrimaryButton must use the PrimaryFill brand surface", kit.contains("containerColor = OpenTokens.PrimaryFill"))
        assertTrue("OpenPrimaryButton must use cream Paper2 content", kit.contains("contentColor = OpenTokens.Paper2"))
        assertTrue("OpenPrimaryButton must enforce min 64dp height", kit.contains("heightIn(min = 64.dp)"))
        assertTrue("OpenPrimaryButton must apply openHitTarget", kit.contains(".openHitTarget()"))
        assertTrue("OpenPrimaryButton must accept contentDescription", kit.contains("contentDescription: String? = null"))

        // OpenIconButton：64dp 视觉 + openHitTarget + 必填 contentDescription。
        assertTrue("OpenIconButton must size visual chrome to IconButtonVisual (64dp)",
            kit.contains(".size(OpenTokens.IconButtonVisual)"))
        assertTrue("OpenIconButton must apply openHitTarget", kit.contains(".openHitTarget()"))
        assertTrue("OpenIconButton must require contentDescription parameter",
            Regex("fun OpenIconButton\\([\\s\\S]*?contentDescription: String,").containsMatchIn(kit))

        // OpenSegmented：每段 ≥60dp。
        assertTrue("OpenSegmented segments must be at least HitMin (60dp) high",
            kit.contains("heightIn(min = OpenTokens.HitMin)"))

        // OpenSwitchRow / OpenSliderRow：62dp 行高 + 语义描述。
        val switchRow = kit.substringAfter("fun OpenSwitchRow(").substringBefore("*/")
        assertTrue("OpenSwitchRow must use SliderHitHeight (62dp)",
            switchRow.contains("heightIn(min = OpenTokens.SliderHitHeight)"))
        assertTrue("OpenSwitchRow must attach contentDescription semantics",
            switchRow.contains("contentDescription ="))
        // WP7：交换 / 对照开关传入完整状态语义（swap_desc/pair_desc），
        // 缺省必须回退到行标签，保证普通设置行语义不丢。
        assertTrue("OpenSwitchRow must fall back to label when semanticsDescription is null",
            switchRow.contains("semanticsDescription ?: label"))

        val sliderRow = kit.substringAfter("fun OpenSliderRow(").substringBefore("*/")
        assertTrue("OpenSliderRow must use SliderHitHeight (62dp)",
            sliderRow.contains("heightIn(min = OpenTokens.SliderHitHeight)"))
        assertTrue("OpenSliderRow must attach contentDescription semantics",
            sliderRow.contains("contentDescription = label"))
    }

    @Test
    fun everyOpenIconButtonCallCarriesContentDescription() {
        val uiDir = File(mainKotlin, "ui")
        val ktFiles = uiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("ui source files must exist", ktFiles.size >= 5)

        var callCount = 0
        ktFiles.forEach { file ->
            val source = file.readText(Charsets.UTF_8)
            val regex = Regex("\\bOpenIconButton\\s*\\(")
            regex.findAll(source).forEach { match ->
                val openParen = source.indexOf('(', match.range.first)
                val args = extractBalancedParens(source, openParen)
                    ?: error("unbalanced OpenIconButton call in ${file.name} at ${match.range.first}")
                callCount++
                assertTrue(
                    "${file.name}: OpenIconButton call must pass contentDescription; args=${args.take(120)}",
                    args.contains("contentDescription"),
                )
            }
        }
        // The kit declaration + brand bar + guide + settings header + banner dismiss
        // must all be present and scanned (>= 5 call/declaration sites).
        assertTrue("expected several OpenIconButton sites, found $callCount", callCount >= 5)
    }

    @Test
    fun mainCtaAndBrandSettingsUseDescriptions() {
        val library = read("ui/library/LibraryScreen.kt")
        // 全宽主 CTA：取第一个 OpenPrimaryButton(...) 的平衡参数表。
        val ctaMatch = Regex("\\bOpenPrimaryButton\\s*\\(").find(library)
        assertTrue("LibraryScreen must declare the main OpenPrimaryButton CTA", ctaMatch != null)
        val ctaArgs = extractBalancedParens(library, ctaMatch!!.range.first.let { library.indexOf('(', it) })
            ?: error("unbalanced main CTA call")
        assertTrue("main open-file CTA must carry contentDescription",
            ctaArgs.contains("contentDescription = copy.openFile"))
        // 品牌栏设置钮用 settingsDesc。
        assertTrue("brand settings button must use settingsDesc",
            library.contains("contentDescription = copy.settingsDesc"))
    }

    private fun extractBalancedParens(source: String, openIdx: Int): String? {
        if (openIdx < 0 || source[openIdx] != '(') return null
        var depth = 0
        for (i in openIdx until source.length) {
            when (source[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return source.substring(openIdx + 1, i)
                }
            }
        }
        return null
    }
}
