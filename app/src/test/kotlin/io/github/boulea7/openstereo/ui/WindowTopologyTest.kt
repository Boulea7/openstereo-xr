package io.github.boulea7.openstereo.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP8 窗口拓扑 / 清单 / vibelab 一致性守卫（任务书 WindowTopologyTest）：
 * - [io.github.boulea7.openstereo.OpenStereoApp] 同时声明
 *   [com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer]（W1 主库窗）
 *   与 id 为 `openstereo_player` 的 [com.pico.spatial.ui.foundation.dsl.WindowContainer]（W2）；
 * - AndroidManifest 的 MainPlanarWindow meta-data 与 W1 常量一致；
 * - vibelab.yaml `spatial.containers` 两个 id 与 Kotlin 常量 / Manifest 三方对齐；
 * - WP8 ZeroHover 触觉配置在两个容器的 PicoTheme 内各提供一次。
 */
class WindowTopologyTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private val appSource: String =
        File(root, "app/src/main/kotlin/io/github/boulea7/openstereo/OpenStereoApp.kt")
            .readText(Charsets.UTF_8)
    private val manifest: String =
        File(root, "app/src/main/AndroidManifest.xml").readText(Charsets.UTF_8)
    private val vibelabYaml: String =
        File(root, "vibelab.yaml").readText(Charsets.UTF_8)

    @Test
    fun openStereoAppDeclaresDefaultAndPlayerContainers() {
        assertTrue("OpenStereoApp must build a DefaultWindowContainer (W1)",
            appSource.contains("DefaultWindowContainer {"))
        assertTrue("OpenStereoApp must declare the player window id constant",
            appSource.contains("const val OPENSTEREO_PLAYER_WINDOW_ID = \"openstereo_player\""))
        assertTrue("OpenStereoApp must build a second WindowContainer",
            appSource.contains("WindowContainer("))
        assertTrue("Player WindowContainer must reference the id constant",
            appSource.contains("id = OPENSTEREO_PLAYER_WINDOW_ID"))
        assertTrue("Player container must be Planar", appSource.contains("form = Form.Planar"))
    }

    @Test
    fun zeroHoverHapticConfigurationIsProvidedInBothContainers() {
        val providerLine = "LocalControllerHapticConfiguration provides ZeroHoverBuzzHapticConfiguration"
        val occurrences = appSource.split(providerLine).size - 1
        assertEquals("ZeroHover provider must wrap both WindowContainers", 2, occurrences)
        assertTrue("OpenStereoApp must import the ZeroHover configuration",
            appSource.contains("import io.github.boulea7.openstereo.spatial.ZeroHoverBuzzHapticConfiguration"))
    }

    @Test
    fun manifestDeclaresMainPlanarWindowMetadata() {
        assertTrue("Manifest must declare pico.spatial.windowcontainer.id meta-data",
            manifest.contains("android:name=\"pico.spatial.windowcontainer.id\""))
        assertTrue("Manifest W1 window id must be MainPlanarWindow",
            manifest.contains("android:value=\"MainPlanarWindow\""))
        assertTrue("Manifest must declare planar style",
            manifest.contains("pico.spatial.windowcontainer.style"))
    }

    @Test
    fun vibelabContainerIdsMatchKotlinConstantAndManifest() {
        // vibelab.yaml 中带引号的 id 仅来自 spatial.containers 两项（app.id 为 null）。
        val yamlIds = Regex("id:\\s*\"([^\"]+)\"").findAll(vibelabYaml)
            .map { it.groupValues[1] }
            .toSet()
        assertTrue("vibelab.yaml must list MainPlanarWindow, found $yamlIds",
            yamlIds.contains("MainPlanarWindow"))
        assertTrue("vibelab.yaml must list openstereo_player, found $yamlIds",
            yamlIds.contains("openstereo_player"))
        assertEquals(2, yamlIds.size)

        // 三方字符串交叉一致。
        assertTrue(appSource.contains("\"openstereo_player\""))
        assertTrue(manifest.contains("MainPlanarWindow"))
        assertTrue(vibelabYaml.contains("MainPlanarWindow"))
        assertTrue(vibelabYaml.contains("openstereo_player"))
    }
}
