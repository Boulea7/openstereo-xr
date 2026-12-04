package io.github.boulea7.openstereo.stereo

/** Translate the existing strength slider into total binocular separation as a fraction of eye width. */
internal fun separationFraction(strength: Float, standard: Float = 0.0055f): Float {
    if (!strength.isFinite()) return 0f
    val s = strength.coerceIn(0f, 1f)
    // The existing comfort, standard and strong detents sit at 30%, 45% and 80%.
    return when {
        s <= 0.30f -> s / 0.30f * 0.004f
        s <= 0.45f -> 0.004f + (s - 0.30f) / 0.15f * (standard - 0.004f)
        s <= 0.80f -> standard + (s - 0.45f) / 0.35f * (0.008f - standard)
        else -> 0.008f + (s - 0.80f) / 0.20f * 0.012f
    }
}
