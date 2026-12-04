package io.github.boulea7.openstereo

import androidx.compose.ui.unit.dp
import io.github.boulea7.openstereo.ui.OpenLibraryPlaceholder
import io.github.boulea7.openstereo.ui.OpenPlayerPlaceholder
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.WorldScale
import com.pico.spatial.ui.platform.resize.ContainerResizeType

/** Runtime id of the player window (W2); the main library window is the
 *  Manifest-declared `MainPlanarWindow` (1040x740 dp). */
const val OPENSTEREO_PLAYER_WINDOW_ID = "openstereo_player"

/**
 * OpenStereo Spatial window graph, built by
 * [io.github.boulea7.openstereo.OpenApplication]'s `launch(::openStereoApp)`:
 *
 * 1. [DefaultWindowContainer] — W1 main library window (Manifest meta
 *    MainPlanarWindow, style=1 Planar, 1040x740 dp, dynamic world scale,
 *    material background), hosting the bilingual library skeleton in WP1
 *    and the full OpenStereoScreen from WP3 onward.
 * 2. [WindowContainer] with id [OPENSTEREO_PLAYER_WINDOW_ID] — W2 player
 *    window (1180x860 dp, Planar, Dynamic world scale, material background),
 *    opened at runtime by the controller/navigator once a media item is
 *    selected; WP1 ships its placeholder content.
 *
 * Both windows wrap their content in [PicoTheme] so PICO design controls
 * inherit the Spatial theme and the gaze-hover / pinch input chain.
 */
fun openStereoApp(scope: SpatialAppScope) = with(scope) {
    DefaultWindowContainer {
        PicoTheme {
            OpenLibraryPlaceholder()
        }
    }

    WindowContainer(
        id = OPENSTEREO_PLAYER_WINDOW_ID,
        resizeType = ContainerResizeType.Automatic,
        defaultSize = WindowContainerSize(width = 1180.dp, height = 860.dp, depth = 0.dp),
        form = Form.Planar,
        worldScale = WorldScale.Dynamic,
        enableMaterialBackground = true,
    ) {
        PicoTheme {
            OpenPlayerPlaceholder()
        }
    }
}
