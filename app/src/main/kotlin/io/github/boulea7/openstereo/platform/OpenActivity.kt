package io.github.boulea7.openstereo.platform

import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

/**
 * Spatial launcher activity for OpenStereo (PICO Spatial SDK 6.3.4
 * [SpatialLaunchActivity], a FragmentActivity subclass).
 *
 * WP1 is the compile-checked shell: the Manifest declares the MAIN/LAUNCHER
 * entry plus VIEW/SEND intent filters for content-backed image and video
 * MIME types and the eight configChanges so rotation / density / uiMode
 * changes never recreate the window graph.
 *
 * Later work packages add:
 *  - two SAF OpenDocument launchers (media + external depth map) in WP4;
 *  - onNewIntent resolution of VIEW/SEND shares via the vendored
 *    OpenMediaLaunch helpers in WP4;
 *  - OnBackInvoked routing and keyboard shortcuts (Space / arrows / M / Esc)
 *    in WP5.
 */
class OpenActivity : SpatialLaunchActivity()
