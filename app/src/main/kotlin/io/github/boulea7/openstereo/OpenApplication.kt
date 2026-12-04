package io.github.boulea7.openstereo

import android.app.Application
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.ports.android.OpenStereoControllers
import com.pico.spatial.ui.foundation.dsl.launch

/**
 * OpenStereo application entry.
 *
 * Owns the process-level [OpenStereoController] (WP4 state machine with
 * injected ports and Android adapters) and builds the Spatial window graph via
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
        controller = OpenStereoControllers.create(this)
        launch(::openStereoApp)
    }
}
