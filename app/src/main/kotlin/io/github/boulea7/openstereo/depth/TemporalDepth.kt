package io.github.boulea7.openstereo.depth

import io.github.boulea7.openstereo.app.ports.FramePixels
import kotlin.math.abs

/** The frame worker owns both the last scene signature and the last accepted inverse-depth map. */
internal class TemporalDepth {
    private var signature = IntArray(0)
    private var width = 0
    private var height = 0
    private var previous: FloatArray? = null

    fun reset() {
        width = 0
        height = 0
        previous = null
    }

    /** Check even the frames between inference requests so a cut never reuses an old map. */
    fun beginsScene(frame: FramePixels): Boolean {
        val columns = minOf(frame.width, 16)
        val rows = minOf(frame.height, 9)
        val resized = width != frame.width || height != frame.height
        if (resized) signature = IntArray(columns * rows)
        var difference = 0
        for (y in 0 until rows) {
            val row = ((2 * y + 1) * frame.height / (2 * rows)) * frame.width
            for (x in 0 until columns) {
                val pixel = frame.pixels[row + (2 * x + 1) * frame.width / (2 * columns)]
                val i = y * columns + x
                val old = signature[i]
                difference += abs((pixel shr 16 and 255) - (old shr 16 and 255)) +
                    abs((pixel shr 8 and 255) - (old shr 8 and 255)) + abs((pixel and 255) - (old and 255))
                signature[i] = pixel
            }
        }
        width = frame.width
        height = frame.height
        val cut = resized || difference > signature.size * 3 * 48
        if (cut) previous = null
        return cut
    }

    /** Run once per fresh inference. Repeated display frames must not increase the history weight. */
    fun smooth(current: FloatArray): FloatArray {
        val old = previous
        if (old != null && old.size == current.size) {
            for (i in current.indices) {
                // Large local changes usually mark a moving object; let its edge track the new frame.
                if (abs(old[i] - current[i]) < 0.25f) current[i] += (old[i] - current[i]) * 0.6f
            }
        }
        previous = current
        return current
    }
}
