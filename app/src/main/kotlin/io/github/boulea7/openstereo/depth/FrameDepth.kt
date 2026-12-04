// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
package io.github.boulea7.openstereo.depth

import android.content.Context
import android.graphics.Bitmap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** The media thread owns the cache and requests. The inference thread owns the GPU delegate. */
internal class FrameDepth(context: Context) : AutoCloseable {
    private val app = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "stereo-depth") }
    private var model: MonocularDepth? = null
    private data class Pending(val generation: Long, val result: Future<FloatArray>)
    private var pending: Pending? = null
    private var generation = 0L
    private var lastFrameMs = -1L
    private var lastRequestMs = -1L
    private var width = 0
    private var height = 0
    private var lastVideo = false
    private var latest: FloatArray? = null
    private var closed = false

    fun forFrame(bitmap: Bitmap, timeMs: Long, video: Boolean): FloatArray {
        check(!closed) { "Depth inference is closed." }
        if (bitmap.width != width || bitmap.height != height || timeMs < lastFrameMs || video != lastVideo) {
            reset()
        }
        width = bitmap.width
        height = bitmap.height
        lastFrameMs = timeMs
        lastVideo = video
        // On seek, finish and discard the obsolete request before accepting the new first frame.
        collect(wait = latest == null)
        val cached = latest
        if (cached == null) {
            submit(bitmap, timeMs)
            collect(wait = true)
            return checkNotNull(latest)
        }
        if (video && pending == null && timeMs - lastRequestMs >= 120) submit(bitmap, timeMs)
        return cached
    }

    private fun submit(bitmap: Bitmap, timeMs: Long) {
        check(pending == null)
        // The decoder recycles its frame as soon as stereo synthesis finishes.
        val snapshot = checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, false))
        val result = try {
            executor.submit<FloatArray> {
                try {
                    val runner = model ?: MonocularDepth(app).also { model = it }
                    runner.estimate(snapshot)
                } finally {
                    snapshot.recycle()
                }
            }
        } catch (error: RuntimeException) {
            snapshot.recycle()
            throw error
        }
        lastRequestMs = timeMs
        pending = Pending(generation, result)
    }

    private fun collect(wait: Boolean) {
        val request = pending ?: return
        if (!wait && !request.result.isDone) return
        val depth = try {
            request.result.get()
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IllegalStateException("Interrupted while waiting for depth.", error)
        } catch (error: ExecutionException) {
            pending = null
            if (request.generation == generation) throw IllegalStateException("Depth inference failed.", error.cause)
            return
        }
        pending = null
        if (request.generation == generation) latest = depth
    }

    fun reset() {
        generation++
        latest = null
        width = 0
        height = 0
        lastFrameMs = -1L
        lastRequestMs = -1L
    }

    override fun close() {
        if (closed) return
        closed = true
        reset()
        pending = null
        try {
            // FIFO order ensures the last snapshot is recycled before the delegate is closed.
            executor.submit {
                model?.close()
                model = null
            }.get()
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IllegalStateException("Interrupted while finishing depth inference.", error)
        } catch (error: ExecutionException) {
            throw IllegalStateException("Could not close depth inference.", error.cause)
        } finally {
            executor.shutdown()
        }
    }
}
