package io.github.boulea7.openstereo.depth

/**
 * Depth source modes for the v0.1 pipeline.
 *
 * - [QUICK]: deterministic colour/texture/position prior in
 *   `StereoConverter.estimateRow` (zero model, zero assets).
 * - [MODEL]: on-device MiDaS v2.1 Small FP16 via LiteRT (pinned weights,
 *   auto-degrades to QUICK when the model asset is missing).
 * - [MAP]: user-supplied aligned grayscale depth map (images only; white=near).
 *
 * The enum is the frozen contract referenced by the vendored `ResumeStore`
 * snapshot (originally declared alongside ViewerController).
 */
enum class DepthMode { QUICK, MODEL, MAP }
