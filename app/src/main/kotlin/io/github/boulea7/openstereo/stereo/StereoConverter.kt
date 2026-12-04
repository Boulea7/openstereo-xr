// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); adapted with an independent zero-parallax plane.
package io.github.boulea7.openstereo.stereo

import kotlin.math.abs
import kotlin.math.min

/** Generates side-by-side ARGB views. A supplied, image-aligned depth map uses 0 = far and 1 = near. */
object StereoConverter {
    fun convert(
        pixels: IntArray,
        width: Int,
        height: Int,
        strength: Float,
        swap: Boolean,
        depth: FloatArray? = null,
        convergence: Float = 0f,
    ): IntArray {
        require(width > 0 && height > 0)
        require(width.toLong() * height == pixels.size.toLong() && pixels.size <= Int.MAX_VALUE / 2)
        require(depth == null || depth.size == pixels.size) { "Depth map and image dimensions must match" }
        val output = IntArray(pixels.size * 2)
        val amplitude = if (strength.isFinite()) strength.coerceIn(0f, 1f) * width * 0.01f else 0f
        val plane = if (convergence.isFinite()) convergence.coerceIn(0f, 1f) else 0.5f
        val rowDepth = FloatArray(width)
        val zBuffer = FloatArray(width)
        for (y in 0 until height) {
            val source = y * width
            val row = 2 * source
            if (amplitude == 0f) {
                pixels.copyInto(output, row, source, source + width)
                pixels.copyInto(output, row + width, source, source + width)
                continue
            }
            if (depth == null) {
                estimateRow(pixels, width, height, y, rowDepth)
            } else {
                for (x in 0 until width) {
                    val z = depth[source + x]
                    rowDepth[x] = if (z.isFinite()) z.coerceIn(0f, 1f) else 0f
                }
            }
            val left = if (swap) row + width else row
            val right = if (swap) row else row + width
            project(pixels, source, rowDepth, amplitude, plane, output, left, zBuffer)
            project(pixels, source, rowDepth, -amplitude, plane, output, right, zBuffer)
        }
        return output
    }

    // A small pictorial prior for material with no depth map. Contrasting foreground
    // and fine detail tend to be nearer than the colours around the sides of a scene.
    // Its output is relative and has no unit of physical distance.
    // WP7: visibility widened from private to internal so depth.QuickDepthProvider
    // can reuse the exact frozen prior; the math is unchanged.
    internal fun estimateRow(pixels: IntArray, width: Int, height: Int, y: Int, result: FloatArray) {
        val row = y * width
        val inset = (width / 20).coerceAtMost(width - 1)
        val above = (y - height / 80).coerceAtLeast(0) * width
        val below = (y + height / 80).coerceAtMost(height - 1) * width
        fun reference(edge: Int, inner: Int): Int {
            val outer = blend(pixels[above + edge], pixels[below + edge], 128)
            val inside = blend(pixels[above + inner], pixels[below + inner], 128)
            return blend(outer, inside, 128)
        }
        val left = reference(0, inset)
        val right = reference(width - 1, width - 1 - inset)
        val floor = 0.14f * (y + 0.5f) / height
        val radius = (width / 160).coerceAtLeast(1)
        for (x in 0 until width) {
            val color = pixels[row + x]
            val separation = min(rgbDistance(color, left), rgbDistance(color, right))
            val local = rgbDistance(pixels[row + (x - radius).coerceAtLeast(0)],
                pixels[row + (x + radius).coerceAtMost(width - 1)])
            result[x] = floor + 0.77f * separation / (separation + 75f) + 0.08f * local / (local + 120f)
        }
    }

    private fun rgbDistance(a: Int, b: Int): Int =
        abs(((a ushr 16) and 255) - ((b ushr 16) and 255)) +
            abs(((a ushr 8) and 255) - ((b ushr 8) and 255)) + abs((a and 255) - (b and 255))

    private fun project(
        source: IntArray, row: Int, depths: FloatArray, amplitude: Float, plane: Float,
        output: IntArray, start: Int, zBuffer: FloatArray,
    ) {
        val last = depths.lastIndex
        zBuffer.fill(-1f)
        for (x in 0..last) {
            val z = depths[x]
            val offset = amplitude * (z - plane)
            val distance = (abs(offset) + 0.5f).toInt()
            val target = if (offset >= 0f) x + distance else x - distance
            if (target in 0..last && z > zBuffer[target]) zBuffer[target] = z
        }
        // Inverse sample the visible surface at subpixel precision.
        for (x in 0..last) {
            val z = zBuffer[x]
            if (z < 0f) continue
            val sample = (x - amplitude * (z - plane)).coerceIn(0f, last.toFloat())
            val a = sample.toInt()
            val weight = ((sample - a) * 256f + 0.5f).toInt()
            output[start + x] = blend(source[row + a], source[row + min(a + 1, last)], weight)
        }
        // Newly uncovered pixels have no source observation. Extend the farther
        // visible surface rather than dragging a foreground silhouette behind it.
        var x = 0
        while (x <= last) {
            if (zBuffer[x] >= 0f) {
                x++
                continue
            }
            val first = x
            while (x <= last && zBuffer[x] < 0f) x++
            val left = (first - 1).takeIf { it >= 0 } ?: x
            val right = x.takeIf { it <= last } ?: left
            val leftColor = output[start + left]
            val rightColor = output[start + right]
            for (hole in first until x) {
                output[start + hole] = when {
                    zBuffer[left] + 0.035f < zBuffer[right] -> leftColor
                    zBuffer[right] + 0.035f < zBuffer[left] -> rightColor
                    else -> blend(leftColor, rightColor, (hole - first + 1) * 256 / (x - first + 1))
                }
            }
        }
    }

    // Interpolate in premultiplied-alpha space for PNGs with transparent edges.
    private fun blend(a: Int, b: Int, weight: Int): Int {
        if (weight == 0 || a == b) return a
        if (weight == 256) return b
        val aWeight = (a ushr 24) * (256 - weight)
        val bWeight = (b ushr 24) * weight
        val sum = aWeight + bWeight
        if (sum == 0) return 0
        val alpha = (sum + 128) ushr 8
        val fraction = if ((a ushr 24) == (b ushr 24)) weight else (bWeight * 256 + sum / 2) / sum
        fun channel(shift: Int): Int {
            val from = (a ushr shift) and 255
            val to = (b ushr shift) and 255
            return from + (((to - from) * fraction + 128) shr 8)
        }
        return (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
