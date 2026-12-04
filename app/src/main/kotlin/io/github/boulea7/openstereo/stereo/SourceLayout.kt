package io.github.boulea7.openstereo.stereo

import io.github.boulea7.openstereo.app.ports.FramePixels

/** Packed layouts describe samples as stored. The display corrects half-resolution eye aspect. */
enum class SourceLayout(val eyeAspectScale: Float = 1f) {
    MONO, SBS, HALF_SBS(2f), TOP_BOTTOM, HALF_TOP_BOTTOM(0.5f), SPATIAL;

    companion object {
        private val separators = Regex("[^a-z0-9]+")
        private val sbsNames = setOf("sbs", "fsbs", "3dsbs", "jps", "pns")
        private val verticalNames = setOf("ou", "tb", "ftb", "fou", "3dtb")
        private val spatialNames = setOf("180", "360", "vr180", "vr360", "pano", "panorama", "equirectangular", "mvhevc", "mpo")

        fun detect(name: String, metadata: SourceLayout?): SourceLayout {
            val named = fromName(name)
            // st3d specifies packing direction but carries no half-resolution flag.
            if (metadata == SBS && named == HALF_SBS || metadata == TOP_BOTTOM && named == HALF_TOP_BOTTOM) return named
            return metadata ?: named
        }

        fun fromName(name: String): SourceLayout {
            val tokens = name.substringAfterLast('/').lowercase().split(separators)
            val joined = tokens.joinToString("-")
            return when {
                "hsbs" in tokens || "half-sbs" in joined || "half-side-by-side" in joined -> HALF_SBS
                "hou" in tokens || "htb" in tokens || "half-ou" in joined || "half-tb" in joined ||
                    "half-top-bottom" in joined || "half-over-under" in joined -> HALF_TOP_BOTTOM
                tokens.any { it in sbsNames } || "side-by-side" in joined -> SBS
                tokens.any { it in verticalNames } ||
                    "top-bottom" in joined || "over-under" in joined -> TOP_BOTTOM
                tokens.any { it in spatialNames } ||
                    "mv-hevc" in joined -> SPATIAL
                else -> MONO
            }
        }
    }

    /** Keep detected stereo out of the mono estimator, including when an older profile says mono. */
    fun withOverride(choice: SourceLayout?): SourceLayout =
        if (choice == null || (this != MONO && choice == MONO)) this else choice

    fun unpack(frame: FramePixels, swap: Boolean): FramePixels {
        val horizontal = this == SBS || this == HALF_SBS
        val vertical = this == TOP_BOTTOM || this == HALF_TOP_BOTTOM
        val w = frame.width
        val h = frame.height
        require(w > 0 && h > 0 && w.toLong() * h == frame.pixels.size.toLong())
        val eyeWidth = if (horizontal && w >= 2) w / 2 else w
        val eyeHeight = if (vertical && h >= 2) h / 2 else h
        if (horizontal && !swap && w == 2 * eyeWidth) return frame
        val pairWidth = eyeWidth * 2
        val pair = IntArray(pairWidth * eyeHeight)
        // For odd sizes drop the center seam and retain the outer edge of each eye.
        val secondEye = if (vertical) (h - eyeHeight) * w else w - eyeWidth
        for (y in 0 until eyeHeight) {
            val first = y * w
            val second = first + secondEye
            val row = y * pairWidth
            val left = if (swap) second else first
            val right = if (swap) first else second
            frame.pixels.copyInto(pair, row, left, left + eyeWidth)
            frame.pixels.copyInto(pair, row + eyeWidth, right, right + eyeWidth)
        }
        return FramePixels(pairWidth, eyeHeight, pair)
    }
}
