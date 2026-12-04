package io.github.boulea7.openstereo

import android.app.Application
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.ports.android.OpenStereoControllers
import com.pico.spatial.ui.foundation.dsl.launch

/**
 * OpenStereo application entry.
 *
 * Owns the process-level [OpenStereoController] (WP4 state machine with
 * injected ports and Android adapters; WP6 起调度走 stereo-frames HandlerThread)
 * and builds the Spatial window graph via [launch] — the main library
 * [DefaultWindowContainer] (Manifest meta MainPlanarWindow, 1040x740 dp) plus
 * the player [WindowContainer] (`openstereo_player`, 1180x860 dp).
 *
 * [closePlayerWindowHook] 由 W2 [io.github.boulea7.openstereo.ui.player.PlayerWindow]
 * 在组合时注册（经 SpatialNavigator 幂等关闭容器），供 Activity 的返回回调在
 * 控制器无面板可关时关闭 W2；进程级单例不持有 Compose / Activity。
 */
class OpenApplication : Application() {

    /** Process-wide controller seam; initialized in [onCreate]. */
    lateinit var controller: OpenStereoController
        private set

    /** W2 放映窗关闭钩子（PlayerWindow 注册 / 注销）；null 时返回路径走 finish。 */
    @Volatile
    var closePlayerWindowHook: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        controller = OpenStereoControllers.create(this)
        launch(::openStereoApp)
    }
}
