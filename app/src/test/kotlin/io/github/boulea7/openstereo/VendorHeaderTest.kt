package io.github.boulea7.openstereo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP2 vendoring contract: every relocated kernel file carries the
 * OPENSTEREO-VENDOR header with the locked source commit, no old package name
 * remains in main sources, the model script keeps its provenance/pins, and
 * THIRD_PARTY_NOTICES.md registers every vendored file name.
 */
class VendorHeaderTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private fun read(relative: String): String = File(root, relative).readText(Charsets.UTF_8)

    private val sourceCommit = "9e9a46cba8776debb04727265efb6d02314850a3"

    /** The ten relocated Kotlin files: nine frozen kernel files plus the
     *  platform launch-intent helper (ViewerLaunch -> OpenMediaLaunch). */
    private val vendoredKotlin = listOf(
        "app/src/main/kotlin/io/github/boulea7/openstereo/stereo/StereoConverter.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/stereo/StereoSurface.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/depth/MonocularDepth.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/depth/FrameDepth.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/media/PlaybackSize.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/media/MediaInput.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/media/StreamingVideo.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/audio/MovieAudio.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/data/ResumeStore.kt",
        "app/src/main/kotlin/io/github/boulea7/openstereo/platform/OpenMediaLaunch.kt",
    )

    @Test
    fun everyVendoredKotlinFileCarriesVendorHeaderAndSourceCommit() {
        for (relative in vendoredKotlin) {
            val text = read(relative)
            assertTrue("$relative must carry the OPENSTEREO-VENDOR marker", text.contains("OPENSTEREO-VENDOR"))
            assertTrue("$relative must record source commit $sourceCommit", text.contains(sourceCommit))
            assertTrue("$relative must state the MIT license", text.contains("MIT"))
            assertTrue(
                "$relative must use the relocated package",
                text.contains("package io.github.boulea7.openstereo"),
            )
        }
    }

    @Test
    fun prepareModelScriptCarriesMarkerAndPinnedIdentity() {
        val script = read("tools/prepare_model.py")
        assertTrue(script.contains("OPENSTEREO-VENDOR"))
        assertTrue(script.contains("bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca"))
        assertTrue(script.contains("60029dd423757afaed8f7a38fb4042b105ca1f6e"))
        assertTrue(script.contains("33_507_904"))
        // Default staging directory stays at <root>/app/build/generated/depth-assets.
        assertTrue(script.contains("app/build/generated/depth-assets"))
        assertTrue(script.contains("--source"))
        assertTrue(script.contains("--out-dir"))
    }

    @Test
    fun mainSourcesContainNoOldPackageName() {
        // Assembled at runtime so the old coordinate never appears as a literal
        // in app/src (the WP2 tree-wide grep gate expects zero occurrences).
        val oldPackage = "dev.spacepro" + ".stereoviewer"
        val mainKotlin = File(root, "app/src/main/kotlin")
        val offenders = mainKotlin.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .mapNotNull { file ->
                val text = file.readText(Charsets.UTF_8)
                if (text.contains(oldPackage)) file.relativeTo(root).path else null
            }
            .toList()
        assertTrue("Old package name residue: $offenders", offenders.isEmpty())
    }

    @Test
    fun noticesRegisterEveryVendoredFileName() {
        val notices = read("THIRD_PARTY_NOTICES.md")
        val registered = listOf(
            "StereoConverter.kt",
            "StereoSurface.kt",
            "MonocularDepth.kt",
            "FrameDepth.kt",
            "PlaybackSize.kt",
            "MediaInput.kt",
            "StreamingVideo.kt",
            "MovieAudio.kt",
            "ResumeStore.kt",
            "OpenMediaLaunch.kt",
            "prepare_model.py",
            "check_model.py",
            "render_motion.py",
            "render_sync_sample.py",
            "model-licenses",
            "spatial-lint",
        )
        for (name in registered) {
            assertTrue("THIRD_PARTY_NOTICES.md must register $name", notices.contains(name))
        }
    }
}
