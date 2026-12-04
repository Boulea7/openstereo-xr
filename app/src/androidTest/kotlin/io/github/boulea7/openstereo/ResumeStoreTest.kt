package io.github.boulea7.openstereo

import io.github.boulea7.openstereo.data.ResumeEntry
import io.github.boulea7.openstereo.data.ResumeStore
import io.github.boulea7.openstereo.depth.DepthMode

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ResumeStoreTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefsName = "resume-store-test-${UUID.randomUUID()}"
    private val prefs = app.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val isolated = object : ContextWrapper(app) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
    }
    private val media = "content://io.github.boulea7.openstereo.resume.test/document/primary%3AMovies%2Fclip.mp4"
    private val map = "content://io.github.boulea7.openstereo.resume.test/document/depth"
    private val granted = mutableSetOf(media, map)
    private val released = mutableListOf<String>()
    private val blockedReleases = mutableSetOf<String>()
    private val movie = ResumeEntry(media, "山 & 光 🎬.mp4", true, 9_000L, 2_350L, .68f,
        swapped = true, previewPair = true, muted = true, depthMode = DepthMode.MODEL)
    private val photo = movie.copy(video = false, durationMs = 0L, positionMs = 0L,
        depthMode = DepthMode.MAP, mapUri = map)

    private fun recordingStore(context: Context = isolated): ResumeStore = object : ResumeStore(context) {
        override fun hasReadGrant(uri: Uri) = uri.toString() in granted

        override fun takeReadGrant(uri: Uri) {
            granted.add(uri.toString())
        }

        // Only the OS permission calls are replaced. The store still decides ownership and release timing.
        override fun releaseReadGrant(uri: Uri) {
            released.add(uri.toString())
            if (uri.toString() in blockedReleases) throw SecurityException()
            granted.remove(uri.toString())
        }
    }

    @After fun removeTestPreferences() {
        app.deleteSharedPreferences(prefsName)
    }

    @Test fun readingAfterRecreationPreservesAllSettingsAndARevokedRecordCanStillBeForgotten() {
        assertEquals(movie, recordingStore().write(movie))
        val reopened = recordingStore()
        assertEquals(movie, reopened.read())
        granted.clear()
        assertEquals(movie, reopened.read())
        assertTrue(reopened.clear())
        assertNull(reopened.read())
        assertEquals(listOf(media), released)
    }

    @Test fun replacingSwappedRolesOrReusingOneUriReleasesExactlyTheUnreferencedGrants() {
        val store = recordingStore()
        store.write(photo)
        assertEquals(photo, store.read())
        val exchanged = photo.copy(uri = map, mapUri = media)
        store.write(exchanged)
        assertEquals(exchanged, store.read())
        assertTrue(released.isEmpty())
        val shared = photo.copy(mapUri = media)
        store.write(shared)
        store.write(shared)
        assertEquals(shared, store.read())
        assertEquals(listOf(map), released)
        store.clear()
        store.clear()
        assertEquals(listOf(map, media), released)
    }

    @Test fun temporaryMediaAndInvalidAuthoritiesPreserveThePreviousRecord() {
        val store = recordingStore()
        store.write(movie)
        val temporary = "$media/transient"
        assertNull(store.write(movie.copy(uri = temporary)))
        val systemStore = ResumeStore(isolated)
        assertFalse(systemStore.retainRead(Uri.parse(temporary), offered = false))
        assertFalse(systemStore.retainRead(Uri.parse(temporary), offered = true))
        for (invalid in listOf("file:///photos/a", "content:/a", "content:///a", "content://bad%2Fname/a")) {
            granted.add(invalid)
            assertFalse(store.retainRead(Uri.parse(invalid), offered = true))
            assertNull(store.write(movie.copy(uri = invalid)))
        }
        assertEquals(movie, store.read())
        assertTrue(released.isEmpty())
    }

    @Test fun missingOrMistypedDataAndAnUnknownModeRecoverWithoutThrowing() {
        val store = recordingStore()
        assertNull(store.read())
        assertTrue(prefs.edit().putString("uri", media).putString("video", "yes").commit())
        assertNull(store.read())
        assertTrue(prefs.edit().putBoolean("video", true).putInt("title", 42)
            .putString("depthMode", "REMOVED_MODE").putLong("durationMs", 750L)
            .putLong("positionMs", Long.MAX_VALUE).putBoolean("strength", false).commit())
        val result = requireNotNull(store.read())
        assertEquals("clip.mp4", result.title)
        assertEquals(DepthMode.QUICK, result.depthMode)
        assertEquals(750L, result.positionMs)
        assertEquals(.45f, result.strength, 0f)
        assertTrue(prefs.edit().putLong("durationMs", -10L).putFloat("strength", Float.NaN).commit())
        val damaged = requireNotNull(store.read())
        assertEquals(0L, damaged.durationMs)
        assertEquals(0L, damaged.positionMs)
        assertEquals(.45f, damaged.strength, 0f)
    }

    @Test fun aMapNeedsAReadGrantAndCanBeKeptWhileAnotherDepthModeIsActive() {
        val store = recordingStore()
        granted.remove(map)
        val saved = store.write(photo.copy(durationMs = 100L, positionMs = 50L, strength = Float.POSITIVE_INFINITY))
        assertEquals(photo.copy(depthMode = DepthMode.QUICK, mapUri = null, strength = .45f), saved)
        assertEquals(saved, store.read())
        granted.add(map)
        val inactive = photo.copy(depthMode = DepthMode.MODEL)
        store.write(inactive.copy(strength = -1f))
        assertEquals(inactive.copy(strength = 0f), store.read())
        store.write(movie.copy(depthMode = DepthMode.MAP, mapUri = map, strength = 2f, positionMs = -5L))
        assertEquals(movie.copy(depthMode = DepthMode.QUICK, strength = 1f, positionMs = 0L), store.read())
        assertEquals(listOf(map), released)
    }

    @Test fun revokedMediaRejectsTheEditAndOnlyTheNewUnreferencedMapGrantIsReturned() {
        val store = recordingStore()
        val original = photo.copy(depthMode = DepthMode.QUICK, mapUri = null)
        assertEquals(original, store.write(original))
        granted.remove(media)
        granted.remove(map)
        val candidate = Uri.parse(map)
        assertTrue(store.retainRead(candidate, offered = true))
        assertTrue(store.hasReadGrant(candidate))
        assertNull(store.write(photo))
        assertEquals(original, store.read())
        store.releaseIfUnused(candidate)
        store.releaseIfUnused(candidate)
        assertFalse(store.hasReadGrant(candidate))
        val unrelated = Uri.parse("$map/unrelated")
        granted.add(unrelated.toString())
        assertTrue(store.retainRead(unrelated, offered = false))
        store.releaseIfUnused(unrelated)
        assertTrue(store.hasReadGrant(unrelated))
        assertEquals(listOf(map), released)
        assertEquals(original, store.read())
    }

    @Test fun clearingRetriesAReadGrantThatTheSystemStillHolds() {
        val store = recordingStore()
        assertEquals(photo, store.write(photo))
        blockedReleases.add(map)
        assertFalse(store.clear())
        assertNull(store.read())
        assertFalse(store.hasReadGrant(Uri.parse(media)))
        assertTrue(store.hasReadGrant(Uri.parse(map)))
        blockedReleases.clear()
        assertTrue(store.clear())
        assertFalse(store.hasReadGrant(Uri.parse(map)))
        assertEquals(listOf(media, map, map), released)
    }

    @Test fun aReportedCommitFailureKeepsTheLastConfirmedRecordAndItsPermissionUntilRetry() {
        var fail = false
        val reportingPrefs = object : SharedPreferences by prefs {
            override fun edit(): SharedPreferences.Editor {
                val editor = prefs.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun commit() = editor.commit() && !fail
                }
            }
        }
        val context = object : ContextWrapper(isolated) {
            override fun getSharedPreferences(name: String, mode: Int) = reportingPrefs
        }
        val store = recordingStore(context)
        assertEquals(movie, store.write(movie))
        granted.remove(map)
        val candidate = Uri.parse(map)
        assertTrue(store.retainRead(candidate, offered = true))
        fail = true
        assertNull(store.write(photo))
        assertEquals(movie, recordingStore(context).read())
        store.releaseIfUnused(candidate)
        assertFalse(store.hasReadGrant(candidate))
        assertFalse(store.clear())
        assertEquals(movie, store.read())
        assertTrue(store.hasReadGrant(Uri.parse(media)))
        fail = false
        assertTrue(store.clear())
        assertNull(store.read())
        assertEquals(listOf(map, media), released)
    }
}
