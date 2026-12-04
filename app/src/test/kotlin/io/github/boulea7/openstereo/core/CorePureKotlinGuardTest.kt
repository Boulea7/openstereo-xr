package io.github.boulea7.openstereo.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 架构守卫（WP3）：`core/` 与 `i18n/` 是无 Android 依赖的纯 Kotlin 层，
 * 必须能在 JVM 单测中直接加载与驱动（时间注入、纯函数、键表）。
 *
 * 一旦这两个目录出现 `import android.*` / `import androidx.*`，
 * 控制器核心逻辑就会被框架类型污染、无法在纯 JVM 测试中确定性验证。
 */
class CorePureKotlinGuardTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    @Test
    fun coreAndI18nSourcesHaveNoAndroidOrAndroidxImports() {
        val dirs = listOf(
            "app/src/main/kotlin/io/github/boulea7/openstereo/core",
            "app/src/main/kotlin/io/github/boulea7/openstereo/i18n",
        )
        var scanned = 0
        for (relative in dirs) {
            val dir = File(root, relative)
            assertTrue("pure layer directory must exist: $relative", dir.isDirectory)
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                scanned++
                file.readLines(Charsets.UTF_8).forEachIndexed { index, line ->
                    val trimmed = line.trimStart()
                    assertFalse(
                        "${file.relativeTo(root)}:${index + 1} must not import Android: $line",
                        trimmed.startsWith("import android."),
                    )
                    assertFalse(
                        "${file.relativeTo(root)}:${index + 1} must not import AndroidX: $line",
                        trimmed.startsWith("import androidx."),
                    )
                }
            }
        }
        assertTrue("expected to scan the WP3 core/i18n files (3 core + 1 i18n)", scanned >= 4)
    }

    @Test
    fun corePoliciesAreCallableOnPlainJvm() {
        // 直接触碰核心 API，确保类在无 Android stub 的 JVM 上可加载。
        val clock = PlaybackClock({ 0L }).apply { durationMs = 1_000L }
        clock.reset(0L, 0L)
        assertEquals(0L, clock.positionMs(null, audioActive = false))
        assertEquals("0:00", formatClock(0L))
        assertEquals(
            KeyAction.TOGGLE_PLAY,
            PlaybackPolicy.routeKey(KeyPress(KeyCodes.KEYCODE_SPACE, false, FocusTarget.OTHER, true)),
        )
        val throttle = DepthThrottlePolicy({ 0L })
        assertTrue(throttle.shouldRequest("1x1", 0L))
        val cache = LatestDepthCache<Int>()
        cache.put(1)
        assertEquals(1, cache.get())
        assertEquals(StrengthPreset.STANDARD, StrengthPreset.matchPreset(0.45f))
    }
}
