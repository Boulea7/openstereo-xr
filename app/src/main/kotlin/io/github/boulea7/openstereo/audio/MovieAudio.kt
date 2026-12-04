// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
package io.github.boulea7.openstereo.audio

import io.github.boulea7.openstereo.media.containsAudioTrack
import io.github.boulea7.openstereo.media.supportsAudioTrack

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.util.concurrent.Executors
import kotlin.math.abs

/** Commands and callbacks run on the main looper. Each successful play makes audio the media clock. */
internal interface MovieAudio : Closeable {
    fun prepare(uri: Uri, onReady: (Boolean) -> Unit)
    fun play(atMs: Long): Boolean
    fun pause()
    fun seekTo(positionMs: Long)
    fun setMuted(muted: Boolean)
    fun positionMs(): Long?
    override fun close()
}

internal fun createMovieAudio(
    context: Context,
    forceSilent: Boolean = false,
    onInterrupted: (Long) -> Unit = {},
    onEnded: (Long) -> Unit = {},
): MovieAudio = LocalMovieAudio(context.applicationContext, forceSilent, onInterrupted, onEnded)

private val audioFiles = Executors.newFixedThreadPool(2) { work ->
    Thread(work, "movie-audio-file").apply { isDaemon = true }
}

private class LocalMovieAudio(
    private val context: Context,
    private val forceSilent: Boolean,
    private val onInterrupted: (Long) -> Unit,
    private val onEnded: (Long) -> Unit,
) : MovieAudio {
    private val main = Handler(Looper.getMainLooper())
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
    private var focus: AudioFocusRequest? = null
    private var lookup: CancellationSignal? = null
    private var readyCallback: ((Boolean) -> Unit)? = null
    private var player: MediaPlayer? = null
    private var ready = false
    private var closed = false
    private var active = false
    private var started = false
    private var muted = false
    private var completed = false
    private var durationMs = 0L
    private var lastPosition = 0L
    private var seekInFlight: Long? = null
    private var latestSeek: Long? = null

    private fun mainThread() = check(Looper.myLooper() == main.looper) { "MovieAudio needs the main looper." }
    private val silent: Boolean get() = forceSilent || muted

    override fun prepare(uri: Uri, onReady: (Boolean) -> Unit) {
        mainThread()
        if (closed) { onReady(false); return }
        discardSource()
        if (uri.scheme != ContentResolver.SCHEME_CONTENT &&
            (uri.scheme != ContentResolver.SCHEME_ANDROID_RESOURCE || uri.authority != context.packageName)) {
            onReady(false)
            return
        }
        val request = CancellationSignal()
        lookup = request
        readyCallback = onReady
        audioFiles.execute {
            var file: AssetFileDescriptor? = null
            try {
                file = context.contentResolver.openAssetFileDescriptor(uri, "r", request)
                if (file != null && !request.isCanceled && containsAudioTrack(file)) {
                    val audioFile = file
                    if (main.post {
                            try {
                                if (lookup === request && !closed) preparePlayer(audioFile)
                            } finally {
                                try { audioFile.close() } catch (_: Exception) { }
                            }
                        }) file = null // Ownership moves to the main-looper callback.
                } else {
                    main.post { if (lookup === request) finishPrepare(false) }
                }
            } catch (_: Exception) {
                main.post { if (lookup === request) finishPrepare(false) }
            } finally {
                try { file?.close() } catch (_: Exception) { }
            }
        }
    }

    private fun preparePlayer(file: AssetFileDescriptor) {
        try {
            val p = MediaPlayer()
            player = p
            p.setAudioAttributes(attributes)
            p.setVolume(0f, 0f)
            p.setOnErrorListener { source, _, _ ->
                if (player === source) playerFailed()
                true
            }
            p.setOnPreparedListener { source ->
                if (player !== source) return@setOnPreparedListener
                if (!hasPreparedAudio(source)) {
                    playerFailed()
                    return@setOnPreparedListener
                }
                ready = true
                durationMs = try { source.duration.toLong().coerceAtLeast(0L) } catch (_: Exception) { 0L }
                val pending = latestSeek
                latestSeek = null
                if (pending != null) submitSeek(pending)
                if (player === source) finishPrepare(true)
            }
            p.setOnSeekCompleteListener { source ->
                if (player !== source || seekInFlight == null) return@setOnSeekCompleteListener
                val finished = seekInFlight
                val requested = latestSeek
                latestSeek = null
                seekInFlight = null
                if (requested != null && requested != finished) submitSeek(requested)
                else if (active) startNative()
            }
            p.setOnCompletionListener { source ->
                if (player !== source || !active || seekInFlight != null) return@setOnCompletionListener
                val end = if (durationMs > 0L) durationMs else clock()
                completed = true
                active = false
                started = false
                lastPosition = end
                volume(0f)
                releaseFocus()
                onEnded(end)
            }
            if (file.declaredLength >= 0) p.setDataSource(file.fileDescriptor, file.startOffset, file.declaredLength)
            else p.setDataSource(file.fileDescriptor)
            p.prepareAsync()
        } catch (_: Exception) {
            playerFailed()
        }
    }

    private fun hasPreparedAudio(source: MediaPlayer): Boolean {
        val type = MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO
        return try {
            val tracks = source.trackInfo
            val usable = tracks.indices.filter { i ->
                val track = tracks[i]
                track.trackType == type && track.format?.let { format ->
                    !format.containsKey(MediaFormat.KEY_MIME) || supportsAudioTrack(format)
                } != false
            }
            if (usable.isEmpty()) return false
            val current = source.getSelectedTrack(type)
            if (current in usable) return true
            source.selectTrack(usable.first())
            // Some players expose the selected index only after start. A concrete audio track
            // and an accepted selection suffice at prepare time without starting the clock.
            val selected = source.getSelectedTrack(type)
            selected < 0 || selected in usable
        } catch (_: RuntimeException) { false }
    }

    private fun finishPrepare(success: Boolean) {
        lookup = null
        val notify = readyCallback
        readyCallback = null
        notify?.invoke(success)
    }

    override fun play(atMs: Long): Boolean {
        mainThread()
        if (!ready || closed) return false
        if (!silent && !obtainFocus()) return false
        active = true
        val target = clamp(atMs)
        // Discontinuous starts remain silent until the requested seek has completed.
        if (completed || abs(clock() - target) > 35L) submitSeek(target)
        else if (seekInFlight == null) startNative()
        return active
    }

    private fun startNative() {
        val p = player ?: return
        if (!active || !ready || (!silent && focus == null)) return
        try {
            val level = if (silent) 0f else 1f
            p.setVolume(level, level)
            if (!started) p.start()
            started = true
            completed = false
        } catch (_: Exception) { playerFailed() }
    }

    override fun pause() {
        mainThread()
        active = false
        pauseNative()
        releaseFocus()
    }

    private fun pauseNative() {
        volume(0f)
        if (!started) return
        started = false
        try { player?.pause() } catch (_: Exception) { playerFailed() }
    }

    override fun seekTo(positionMs: Long) {
        mainThread()
        if (closed) return
        if (ready) submitSeek(clamp(positionMs)) else latestSeek = positionMs.coerceAtLeast(0)
    }

    private fun submitSeek(position: Long) {
        val p = player ?: return
        val target = clamp(position)
        pauseNative()
        if (p !== player) return
        completed = false
        lastPosition = target
        if (seekInFlight != null) {
            latestSeek = target
            return
        }
        seekInFlight = target
        try { p.seekTo(target, MediaPlayer.SEEK_CLOSEST) } catch (_: Exception) { playerFailed() }
    }

    override fun setMuted(muted: Boolean) {
        mainThread()
        if (this.muted == muted || closed) return
        this.muted = muted
        if (silent) {
            volume(0f)
            releaseFocus()
        } else if (active) {
            if (!obtainFocus()) interruptPlayback()
            else if (started) volume(1f)
        }
    }

    override fun positionMs(): Long? {
        mainThread()
        return if (active && ready) clock() else null
    }

    private fun clamp(ms: Long) = ms.coerceIn(0L, if (durationMs > 0L) durationMs else Int.MAX_VALUE.toLong())

    private fun clock(): Long {
        latestSeek?.let { return clamp(it) }
        seekInFlight?.let { return it }
        if (ready && !completed) {
            try { player?.currentPosition?.let { if (it >= 0) lastPosition = clamp(it.toLong()) } }
            catch (_: Exception) { }
        }
        return lastPosition
    }

    private fun obtainFocus(): Boolean {
        if (silent || focus != null) return true
        val manager = audioManager ?: return false
        lateinit var request: AudioFocusRequest
        request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes).setAcceptsDelayedFocusGain(false).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                if (focus === request && change < 0) interruptPlayback()
            }, main).build()
        focus = request
        val granted = try { manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED }
            catch (_: Exception) { false }
        if (!granted) focus = null
        return granted
    }

    private fun releaseFocus() {
        val held = focus ?: return
        focus = null
        try { audioManager?.abandonAudioFocusRequest(held) } catch (_: Exception) { }
    }

    private fun interruptPlayback() {
        volume(0f)
        val wasActive = active
        val where = clock()
        pause()
        if (wasActive) onInterrupted(where)
    }

    private fun volume(level: Float) {
        try { player?.setVolume(level, level) } catch (_: Exception) { }
    }

    private fun playerFailed() {
        val callback = readyCallback
        val wasActive = active
        val where = latestSeek ?: seekInFlight ?: lastPosition
        discardSource()
        callback?.invoke(false)
        if (wasActive) onInterrupted(where)
    }

    private fun discardSource() {
        val previous = lookup
        lookup = null
        try { previous?.cancel() } catch (_: Exception) { }
        readyCallback = null
        active = false
        ready = false
        started = false
        completed = false
        seekInFlight = null
        latestSeek = null
        lastPosition = 0L
        durationMs = 0L
        val previousPlayer = player
        player = null
        try { previousPlayer?.setVolume(0f, 0f) } catch (_: Exception) { }
        releaseFocus()
        try { previousPlayer?.release() } catch (_: Exception) { }
    }

    override fun close() {
        mainThread()
        if (closed) return
        closed = true
        discardSource()
    }
}
