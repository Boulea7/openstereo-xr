// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
package io.github.boulea7.openstereo.platform

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri

internal fun shouldHandleMediaLaunch(action: String?, restoring: Boolean, hasSelection: Boolean): Boolean =
    (action == Intent.ACTION_VIEW || action == Intent.ACTION_SEND) && (!restoring || !hasSelection)

internal fun <T : Any> singleLaunchDocument(action: String?, data: T?, stream: T?, clips: Sequence<T?>): T? {
    var selected = when (action) {
        Intent.ACTION_VIEW -> data ?: return null
        Intent.ACTION_SEND -> stream
        else -> return null
    }
    for (item in clips) {
        if (item == null || (selected != null && selected != item)) return null
        selected = item
    }
    if ((data != null && data != selected) || (stream != null && stream != selected)) return null
    return selected
}

internal fun acceptsLaunchType(action: String, declared: String?, clipTypes: List<String>): Boolean {
    fun media(type: String): Boolean {
        val pieces = type.substringBefore(';').trim().lowercase().split('/')
        return pieces.size == 2 && pieces[0] in setOf("image", "video") &&
            pieces[1].isNotBlank() && pieces[1].none { it.isWhitespace() }
    }
    if (declared != null) return media(declared)
    if (clipTypes.isNotEmpty()) return clipTypes.any(::media)
    // Older VIEW providers pass just a content URI. The media decoder checks its actual bytes.
    return action == Intent.ACTION_VIEW
}

internal fun isLocalDocument(scheme: String?, authority: String?): Boolean =
    scheme == ContentResolver.SCHEME_CONTENT && !authority.isNullOrBlank()

internal fun offersPersistableRead(flags: Int): Boolean {
    val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
    return flags and both == both
}

internal data class MediaLaunch(val uri: Uri, val persistableOffered: Boolean)

internal fun resolveMediaLaunch(intent: Intent?, restoring: Boolean, hasSelection: Boolean): MediaLaunch? {
    val action = intent?.action ?: return null
    if (!shouldHandleMediaLaunch(action, restoring, hasSelection)) return null
    val uri = try {
        val clip = intent.clipData
        val types = clip?.description?.let { d -> List(d.mimeTypeCount) { d.getMimeType(it) } }.orEmpty()
        if (!acceptsLaunchType(action, intent.type, types)) return null
        val stream = if (intent.hasExtra(Intent.EXTRA_STREAM)) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) ?: return null
        } else null
        val items = clip?.let { attachments ->
            (0 until attachments.itemCount).asSequence().map { attachments.getItemAt(it).uri }
        } ?: emptySequence()
        singleLaunchDocument(action, intent.data, stream, items) ?: return null
    } catch (_: RuntimeException) {
        // A malformed parcel or a mismatched EXTRA_STREAM must leave the active document alone.
        return null
    }
    if (!isLocalDocument(uri.scheme, uri.authority)) return null
    return MediaLaunch(uri, offersPersistableRead(intent.flags))
}
