// OPENSTEREO-VENDOR: migrated JVM test from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT); package relocated; assertions unchanged.
package io.github.boulea7.openstereo.platform

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMediaLaunchTest {
    private val view = Intent.ACTION_VIEW
    private val send = Intent.ACTION_SEND
    private val picture = "content://fixture/photos/4"
    private val movie = "content://fixture/videos/9"

    @Test fun newExternalMediaAndColdRedeliveryOpenOnceWhileRotationKeepsPlayback() {
        for (action in listOf(view, send)) {
            assertTrue(shouldHandleMediaLaunch(action, restoring = false, hasSelection = true))
            assertTrue(shouldHandleMediaLaunch(action, restoring = true, hasSelection = false))
            assertFalse(shouldHandleMediaLaunch(action, restoring = true, hasSelection = true))
        }
        assertFalse(shouldHandleMediaLaunch(Intent.ACTION_MAIN, false, false))
        assertFalse(shouldHandleMediaLaunch(Intent.ACTION_SEND_MULTIPLE, false, false))
    }

    @Test fun shareAcceptsOneStreamOrClipAndDeduplicatesTheSameUri() {
        assertEquals(picture, singleLaunchDocument(send, null, picture, emptySequence()))
        assertEquals(movie, singleLaunchDocument(send, null, null, sequenceOf(movie)))
        assertEquals(movie, singleLaunchDocument(send, movie, movie, sequenceOf(movie, movie)))
        assertEquals(picture, singleLaunchDocument(view, picture, null, emptySequence()))
        assertEquals(picture, singleLaunchDocument(view, picture, null, sequenceOf(picture)))
    }

    @Test fun conflictingOrEmptySharesCannotReplaceTheCurrentMedia() {
        assertNull(singleLaunchDocument(send, null, picture, sequenceOf(movie)))
        assertNull(singleLaunchDocument(send, null, null, sequenceOf(picture, movie)))
        assertNull(singleLaunchDocument(send, movie, picture, emptySequence()))
        assertNull(singleLaunchDocument(send, null, picture, sequenceOf(null)))
        assertNull(singleLaunchDocument(send, picture, null, emptySequence()))
        assertNull(singleLaunchDocument(view, null, picture, emptySequence()))
        assertNull(singleLaunchDocument(Intent.ACTION_SEND_MULTIPLE, null, picture, sequenceOf(picture)))
    }

    @Test fun onlyLocalProvidersAndPhotoOrVideoTypesAreAccepted() {
        assertTrue(isLocalDocument("content", "fixture"))
        for (scheme in listOf("https", "file", "android.resource", null)) assertFalse(isLocalDocument(scheme, "fixture"))
        for (authority in listOf("", " ", null)) assertFalse(isLocalDocument("content", authority))
        for (type in listOf("image/jpeg", "video/mp4", "image/*", "Video/WebM; codecs=vp9"))
            assertTrue(acceptsLaunchType(send, type, emptyList()))
        for (type in listOf("text/plain", "application/pdf", "image/", "*/*", "video/mp4/foo"))
            assertFalse(acceptsLaunchType(send, type, listOf("image/jpeg")))
        assertTrue(acceptsLaunchType(send, null, listOf("image/png")))
        assertFalse(acceptsLaunchType(send, null, emptyList()))
        assertFalse(acceptsLaunchType(send, null, listOf("text/uri-list")))
        assertTrue(acceptsLaunchType(view, null, emptyList()))
    }

    @Test fun persistenceRequiresBothReadAndPersistableGrants() {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val persist = Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        val write = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        assertTrue(offersPersistableRead(read or persist))
        assertTrue(offersPersistableRead(read or persist or write))
        for (flag in listOf(0, read, persist, write or persist)) assertFalse(offersPersistableRead(flag))
    }
}
