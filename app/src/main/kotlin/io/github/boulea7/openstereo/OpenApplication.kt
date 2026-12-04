package io.github.boulea7.openstereo

import android.app.Application
import io.github.boulea7.openstereo.app.OpenStereoController
import com.pico.spatial.ui.foundation.dsl.launch

/**
 * OpenStereo application entry.
 *
 * Owns the process-level [OpenStereoController] (placeholder in WP1; the real
 * state machine lands in WP3) and builds the Spatial window graph via
 * [launch] — the main library [DefaultWindowContainer] (Manifest meta
 * MainPlanarWindow, 1040x740 dp) plus the player [WindowContainer]
 * (`openstereo_player`, 1180x860 dp).
 */
class OpenApplication : Application() {

    /** Process-wide controller seam; initialized in [onCreate]. */
    lateinit var controller: OpenStereoController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = OpenStereoController()
        launch(::openStereoApp)
    }
}
