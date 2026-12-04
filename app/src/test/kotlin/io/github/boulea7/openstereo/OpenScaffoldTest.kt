package io.github.boulea7.openstereo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP1 scaffold contract tests: baseline version pins, the zero-permission
 * Spatial manifest, the Gradle 8.13 wrapper and the local commit identity.
 *
 * These are pure JVM file/process checks so they run under
 * `./gradlew --offline testDebugUnitTest` without a device or Robolectric.
 */
class OpenScaffoldTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private fun read(relative: String): String = File(root, relative).readText(Charsets.UTF_8)

    @Test
    fun catalogPinsBaselineVersions() {
        val catalog = read("gradle/libs.versions.toml")
        val versionsSection = catalog.substringAfter("[versions]").substringBefore("[libraries]")
        val pins = Regex("""^\s*([A-Za-z0-9_]+)\s*=\s*"([^"]+)"\s*$""", RegexOption.MULTILINE)
            .findAll(versionsSection)
            .associate { it.groupValues[1] to it.groupValues[2] }

        assertEquals("8.13.2", pins["agp"])
        assertEquals("2.1.20", pins["kotlin"])
        assertEquals("6.3.4", pins["spatialBom"])
        assertEquals("1.13.0", pins["coreKtx"])
        assertEquals("1.7.0", pins["annotation"])
        assertEquals("1.6.1", pins["appcompat"])
        assertEquals("4.13.2", pins["junit"])
        assertEquals("20240303", pins["orgJson"])
        assertEquals("1.49.0", pins["roborazzi"])
        assertEquals("4.18.1", pins["robolectric"])
        assertEquals("1.6.1", pins["androidxTestCore"])

        // The five Spatial coordinates are pinned through the BOM in the catalog;
        // LiteRT stays a literal coordinate in app/build.gradle.kts (same as the
        // vendored stereo-viewer baseline).
        assertTrue(catalog.contains("com.pico.spatial"))
        assertTrue(catalog.contains("spatial-ui-design"))
        val appBuild = read("app/build.gradle.kts")
        assertTrue(appBuild.contains("com.google.ai.edge.litert:litert:1.4.2"))
        assertTrue(appBuild.contains("com.google.ai.edge.litert:litert-gpu:1.4.2"))
        assertTrue(appBuild.contains("io.github.boulea7.openstereo"))
    }

    @Test
    fun manifestHasNoPermissionsAndRequiredSpatialMeta() {
        val manifest = read("app/src/main/AndroidManifest.xml")

        // Zero permission declarations — the app is offline by construction.
        assertFalse(
            "Manifest must not declare any uses-permission",
            Regex("<uses-permission").containsMatchIn(manifest),
        )
        assertFalse(manifest.contains("android.permission.INTERNET"))

        // Head tracking feature is optional; OpenCL is optional for the GPU delegate.
        assertTrue(manifest.contains("android:name=\"android.hardware.vr.headtracking\""))
        assertTrue(manifest.contains("android:required=\"false\""))
        assertTrue(manifest.contains("android:name=\"libOpenCL.so\""))

        // Application / activity relocation.
        assertTrue(manifest.contains("android:name=\".OpenApplication\""))
        assertTrue(manifest.contains("android:name=\".platform.OpenActivity\""))
        assertTrue(manifest.contains("android:allowBackup=\"false\""))
        assertTrue(manifest.contains("android:enableOnBackInvokedCallback=\"true\""))
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_spatial_launcher\""))
        assertTrue(manifest.contains("android:label=\"@string/app_name\""))

        // PICO Spatial SDK 6.3.4 required metadata + R1001 icon arrays.
        assertTrue(manifest.contains("pico.spatial.use_experimental_api"))
        assertTrue(manifest.contains("android:value=\"1\""))
        assertTrue(manifest.contains("android:resource=\"@array/icon_3d_list\""))
        assertTrue(manifest.contains("android:resource=\"@array/icon_sdf_list\""))

        // Activity launch/config contract.
        assertTrue(manifest.contains("android:launchMode=\"singleTask\""))
        assertTrue(manifest.contains("android:exported=\"true\""))
        val configChanges = listOf(
            "screenSize", "smallestScreenSize", "screenLayout", "orientation",
            "density", "uiMode", "keyboardHidden", "keyboard",
        )
        configChanges.forEach { token ->
            assertTrue("configChanges must cover $token", manifest.contains(token))
        }

        // MAIN / LAUNCHER plus VIEW/SEND content image+video filters.
        assertTrue(manifest.contains("android.intent.action.MAIN"))
        assertTrue(manifest.contains("android.intent.category.LAUNCHER"))
        assertTrue(manifest.contains("android.intent.action.VIEW"))
        assertTrue(manifest.contains("android.intent.action.SEND"))
        assertTrue(manifest.contains("android:scheme=\"content\""))
        assertTrue(manifest.contains("android:mimeType=\"image/*\""))
        assertTrue(manifest.contains("android:mimeType=\"video/*\""))

        // MainPlanarWindow meta contract (1040x740 dp, Planar, dynamic scale, material).
        assertTrue(manifest.contains("pico.spatial.windowcontainer.id"))
        assertTrue(manifest.contains("MainPlanarWindow"))
        assertTrue(manifest.contains("pico.spatial.windowcontainer.style"))
        assertTrue(manifest.contains("android:value=\"1\""))
        assertTrue(manifest.contains("pico.spatial.windowcontainer.defaultsize"))
        assertTrue(manifest.contains("1040x740"))
        assertTrue(manifest.contains("pico.spatial.windowcontainer.defaultsize.unit"))
        assertTrue(manifest.contains("\"dp\""))
        assertTrue(manifest.contains("pico.spatial.windowcontainer.worldscaletype"))
        assertTrue(manifest.contains("pico.spatial.windowcontainer.materialbackground"))
    }

    @Test
    fun wrapperIsGradle813() {
        val props = read("gradle/wrapper/gradle-wrapper.properties")
        assertTrue(
            "Wrapper must pin Gradle 8.13, got:\n$props",
            props.contains("gradle-8.13-bin.zip"),
        )
        assertTrue(File(root, "gradlew").isFile)
        assertTrue(File(root, "gradle/wrapper/gradle-wrapper.jar").isFile)
    }

    @Test
    fun gitLocalIdentity() {
        fun gitConfig(key: String): String {
            val process = ProcessBuilder("git", "-C", root.absolutePath, "config", key)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText().trim()
            val exit = process.waitFor()
            assertEquals("git config $key failed", 0, exit)
            return output
        }
        assertEquals("Boulea7", gitConfig("user.name"))
        assertEquals("145515129+Boulea7@users.noreply.github.com", gitConfig("user.email"))
        // No remote is configured in the local scaffold.
        val remotes = ProcessBuilder("git", "-C", root.absolutePath, "remote")
            .redirectErrorStream(true).start()
        assertEquals("", remotes.inputStream.bufferedReader().readText().trim())
        assertEquals(0, remotes.waitFor())
    }
}
