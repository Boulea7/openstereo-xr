package io.github.boulea7.openstereo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import io.github.boulea7.openstereo.spatial.ZeroHoverBuzzHapticConfiguration
import io.github.boulea7.openstereo.ui.library.OpenLibraryWindow
import io.github.boulea7.openstereo.ui.library.rememberOpenStereoController
import io.github.boulea7.openstereo.ui.player.PlayerWindow
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.WorldScale
import com.pico.spatial.ui.platform.LocalControllerHapticConfiguration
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
 *    material background). WP5 hosts the full white-glass [OpenLibraryWindow]
 *    (brand bar / open CTA / samples / resume card / guide / empty state /
 *    error banner / settings Subwindow).
 * 2. [WindowContainer] with id [OPENSTEREO_PLAYER_WINDOW_ID] — W2 player
 *    window (1180x860 dp, Planar, Dynamic world scale, material background),
 *    opened at runtime via the SpatialNavigator once a media item is selected;
 *    WP6 hosts the real [PlayerWindow] tree (StereoSurface 分眼舞台 / 顶部栏 /
 *    播放条拖拽提交 / 键盘路由钩子 / 错误横幅）。
 *
 * Both windows wrap their content in [PicoTheme] so PICO design controls
 * inherit the Spatial theme and the gaze-hover / pinch input chain.
 */
fun openStereoApp(scope: SpatialAppScope) = with(scope) {
    DefaultWindowContainer {
        PicoTheme {
            // WP8 Zero Hover Buzz：关闭 PICO 控件 hover/press/step 自动震动，
            // 只保留 OpenHapticPort 在明确提交点的刻意脉冲。
            CompositionLocalProvider(
                LocalControllerHapticConfiguration provides ZeroHoverBuzzHapticConfiguration,
            ) {
                OpenLibraryWindow(rememberOpenStereoController())
            }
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
            CompositionLocalProvider(
                LocalControllerHapticConfiguration provides ZeroHoverBuzzHapticConfiguration,
            ) {
                PlayerWindow(rememberOpenStereoController())
            }
        }
    }
}
