// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
package io.github.boulea7.openstereo.data

import io.github.boulea7.openstereo.depth.DepthMode

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import java.util.WeakHashMap

internal data class ResumeEntry(
    val uri: String,
    val title: String,
    val video: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val strength: Float,
    val swapped: Boolean,
    val previewPair: Boolean,
    val muted: Boolean,
    val depthMode: DepthMode,
    val mapUri: String? = null,
)

private const val DEFAULT_STRENGTH = .45f
private const val MEDIA_URI = "uri"
private const val MAP_URI = "mapUri"

private fun Uri.isContentDocument(): Boolean {
    val provider = authority ?: return false
    return scheme == ContentResolver.SCHEME_CONTENT && !host.isNullOrBlank() &&
        provider.none { it.isWhitespace() || it.isISOControl() || it in "/\\?#" }
}

private fun contentUri(value: Any?): Uri? =
    (value as? String)?.let(Uri::parse)?.takeIf { it.isContentDocument() }

private fun Map<String, *>.referencedUris() = setOfNotNull(contentUri(this[MEDIA_URI]), contentUri(this[MAP_URI]))

private fun ResumeEntry.normalized(map: Uri?): ResumeEntry {
    val duration = if (video) durationMs.coerceAtLeast(0L) else 0L
    val depthMap = if (video) null else map?.toString()
    return copy(
        durationMs = duration,
        positionMs = positionMs.coerceIn(0L, duration),
        strength = if (strength.isFinite()) strength.coerceIn(0f, 1f) else DEFAULT_STRENGTH,
        depthMode = if (depthMode == DepthMode.MAP && depthMap == null) DepthMode.QUICK else depthMode,
        mapUri = depthMap,
    )
}

internal open class ResumeStore(context: Context) {
    private val prefs = context.getSharedPreferences("last_external_media", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver
    private val unsavedGrants = mutableSetOf<Uri>()

    open fun read(): ResumeEntry? {
        val fields = snapshot() ?: return null
        val uri = contentUri(fields[MEDIA_URI]) ?: return null
        val video = fields["video"] as? Boolean ?: return null
        val mode = DepthMode.entries.firstOrNull { it.name == fields["depthMode"] } ?: DepthMode.QUICK
        return ResumeEntry(
            uri = uri.toString(),
            title = fields["title"] as? String ?: uri.lastPathSegment.orEmpty().substringAfterLast('/'),
            video = video,
            durationMs = fields["durationMs"] as? Long ?: 0L,
            positionMs = fields["positionMs"] as? Long ?: 0L,
            strength = fields["strength"] as? Float ?: DEFAULT_STRENGTH,
            swapped = fields["swapped"] as? Boolean ?: false,
            previewPair = fields["previewPair"] as? Boolean ?: false,
            muted = fields["muted"] as? Boolean ?: false,
            depthMode = mode,
        ).normalized(contentUri(fields[MAP_URI]))
    }

    open fun hasReadGrant(uri: Uri): Boolean {
        if (!uri.isContentDocument()) return false
        return try {
            resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        } catch (_: RuntimeException) {
            false
        }
    }

    open fun retainRead(uri: Uri, offered: Boolean): Boolean = synchronized(grantLock) {
        if (!uri.isContentDocument()) return false
        if (hasReadGrant(uri)) return true
        if (!offered) return false
        try {
            takeReadGrant(uri)
        } catch (_: RuntimeException) {
            return false
        }
        if (!hasReadGrant(uri)) return false
        unsavedGrants.add(uri)
        true
    }

    open fun write(entry: ResumeEntry): ResumeEntry? {
        return synchronized(grantLock) {
            val uri = contentUri(entry.uri) ?: return null
            if (!hasReadGrant(uri)) return null
            val previous = snapshot() ?: return null
            val map = if (entry.video) null else contentUri(entry.mapUri)?.takeIf { it == uri || hasReadGrant(it) }
            val saved = entry.normalized(map)
            // Finish the private record on disk before dropping access to the previous selection.
            val committed = commit(previous) {
                putString(MEDIA_URI, saved.uri)
                putString(MAP_URI, saved.mapUri)
                putString("title", saved.title)
                putBoolean("video", saved.video)
                putLong("durationMs", saved.durationMs)
                putLong("positionMs", saved.positionMs)
                putFloat("strength", saved.strength)
                putBoolean("swapped", saved.swapped)
                putBoolean("previewPair", saved.previewPair)
                putBoolean("muted", saved.muted)
                putString("depthMode", saved.depthMode.name)
            }
            if (!committed) return null
            val current = setOfNotNull(uri, map)
            unsavedGrants.removeAll(current)
            releasePrevious(previous.referencedUris() - current)
            saved
        }
    }

    open fun clear(): Boolean {
        return synchronized(grantLock) {
            val previous = snapshot() ?: return false
            if (!commit(previous) { clear() }) return false
            releasePrevious(previous.referencedUris() + unsavedGrants)
            unsavedGrants.isEmpty()
        }
    }

    private fun releasePrevious(uris: Set<Uri>) {
        // A grant named by the old record still belongs to this store after a process restart.
        unsavedGrants.addAll(uris)
        uris.forEach(::releaseIfUnused)
    }

    open fun releaseIfUnused(uri: Uri) {
        synchronized(grantLock) {
            if (uri !in unsavedGrants) return
            val saved = snapshot()?.referencedUris() ?: return
            if (uri in saved) return
            try {
                releaseReadGrant(uri)
            } catch (_: SecurityException) {
                // The system or the provider may already have revoked this grant.
            } catch (_: RuntimeException) {
                return
            }
            if (!hasReadGrant(uri)) unsavedGrants.remove(uri)
        }
    }

    protected open fun takeReadGrant(uri: Uri) {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    protected open fun releaseReadGrant(uri: Uri) {
        resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun snapshot(): Map<String, *>? = synchronized(grantLock) {
        lastCommittedAfterFailure[prefs] ?: try {
            prefs.all
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun commit(previous: Map<String, *>, update: SharedPreferences.Editor.() -> Unit): Boolean {
        val committed = try {
            prefs.edit().apply(update).commit()
        } catch (_: RuntimeException) {
            false
        }
        // Android publishes edits in memory before confirming disk IO. Grant ownership follows the durable record.
        if (committed) lastCommittedAfterFailure.remove(prefs) else lastCommittedAfterFailure[prefs] = previous
        return committed
    }

    private companion object {
        val grantLock = Any()
        val lastCommittedAfterFailure = WeakHashMap<SharedPreferences, Map<String, *>>()
    }
}
