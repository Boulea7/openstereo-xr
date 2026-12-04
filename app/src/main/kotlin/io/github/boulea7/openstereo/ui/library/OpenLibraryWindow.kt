package io.github.boulea7.openstereo.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import io.github.boulea7.openstereo.OpenApplication
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.spatial.LocalOpenHapticPort
import io.github.boulea7.openstereo.spatial.rememberOpenHaptics
import io.github.boulea7.openstereo.ui.LocalOpenPicker
import io.github.boulea7.openstereo.ui.OpenPicker
import io.github.boulea7.openstereo.ui.settings.SettingsSubwindow
import io.github.boulea7.openstereo.ui.player.openPlayerWindow
import io.github.boulea7.openstereo.platform.findOpenActivity

/**
 * W1 主库窗生产宿主（WP5 / WP8）：从 [OpenApplication] 取进程级控制器，收集
 * [io.github.boulea7.openstereo.app.OpenState]，提供 [LocalOpenPicker]
 * （经 [findOpenActivity] 调 [io.github.boulea7.openstereo.platform.OpenActivity]
 * 的 SAF launcher）与 WP8 刻意触觉端口（PICO 手柄脉冲；ZeroHover 配置在
 * OpenStereoApp 层关闭系统自动震动），渲染 [LibraryScreen]，并在
 * `settingsOpen` 时挂载原生 [SettingsSubwindow]。
 *
 * 样片 / 恢复动作先更新控制器，再经 SpatialNavigator 幂等打开 W2 放映窗。
 */
@Composable
fun OpenLibraryWindow(controller: OpenStereoController) {
    val state by controller.state.collectAsState()
    val copy = controller.copy
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val activity = remember(context) { context.findOpenActivity() }

    val picker = remember(activity) {
        object : OpenPicker {
            override fun pickMedia() {
                activity?.pickMedia()
            }

            override fun pickDepth() {
                activity?.pickDepth()
            }
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalOpenPicker provides picker,
        LocalOpenHapticPort provides rememberOpenHaptics(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LibraryScreen(
                state = state,
                copy = copy,
                actions = OpenLibraryActions(
                    onOpenSample = { kind ->
                        controller.openSample(kind)
                        controller.setPlayerWindowVisible(true)
                        openPlayerWindow(navigator)
                    },
                    onResume = {
                        controller.resumeLast()
                        controller.setPlayerWindowVisible(true)
                        openPlayerWindow(navigator)
                    },
                    onDismissResume = controller::dismissResumeCard,
                    onDismissGuide = { controller.setGuideDismissed(true) },
                    onOpenSettings = { controller.setSettingsOpen(true) },
                ),
            )

            if (state.settingsOpen) {
                SettingsSubwindow(
                    controller = controller,
                    onClose = { controller.setSettingsOpen(false) },
                )
            }
        }
    }
}

/** 从 Compose 上下文取进程级控制器的便捷扩展（窗口图 DSL 内使用）。 */
@Composable
fun rememberOpenStereoController(): OpenStereoController {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as OpenApplication).controller }
}
