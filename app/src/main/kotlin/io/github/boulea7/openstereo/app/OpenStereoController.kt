package io.github.boulea7.openstereo.app

/**
 * Process-level OpenStereo controller placeholder (WP1 scaffold).
 *
 * WP3 replaces this with the real single controller: Compose state
 * (frame / title / loading / error / playback / strength / eye order /
 * depth mode / mute / recent record), generation tokens and the media
 * thread ownership. The UI never touches MediaPlayer / MediaCodec / LiteRT
 * directly; all media operations go through the controller.
 */
class OpenStereoController {
    // WP1: no state yet. Kept as the documented process-level seam so
    // OpenApplication already owns the single controller field.
}
