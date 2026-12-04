package io.github.boulea7.openstereo.platform

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.result.contract.ActivityResultContracts
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import io.github.boulea7.openstereo.OpenApplication
import io.github.boulea7.openstereo.core.KeyCodes
import io.github.boulea7.openstereo.ui.player.PlayerKeyRouting

/**
 * Spatial launcher activity for OpenStereo (PICO Spatial SDK 6.3.4
 * [SpatialLaunchActivity], a FragmentActivity subclass).
 *
 * Manifest declares the MAIN/LAUNCHER entry plus VIEW/SEND intent filters for
 * content-backed image and video MIME types and the eight configChanges so
 * rotation / density / uiMode changes never recreate the window graph.
 *
 * 输入与生命周期（WP6）：
 * - 两个 SAF [ActivityResultContracts.OpenDocument] launcher：媒体
 *   （image 与 video 的 MIME 通配）与外部深度图（image 通配）；W1 主 CTA 经
 *   `LocalOpenPicker` 调到 [pickMedia] / [pickDepth]，选中后尝试取持久读授权
 *   （失败不阻断），再交控制器；launch 失败置错误态。
 * - onCreate 调 `controller.attach()`（加载恢复卡）并接受启动 VIEW/SEND
 *   intent（`restoring = savedInstanceState != null`，进程重建时不覆盖已有选择）；
 *   onNewIntent 处理后续「打开方式」并 setIntent。
 * - onResume/onPause 驱动控制器播放循环与检查点；onDestroy detach 并注销返回回调。
 * - [OnBackInvokedCallback]：先交 `controller.handleBack()`（调整/设置面板），
 *   否则若 W2 放映窗开着则经 [OpenApplication.closePlayerWindowHook] 幂等关窗，
 *   都没有才 finish。
 * - [onKeyDown] 经 [PlayerKeyRouting] → PlaybackPolicy 矩阵落到控制器；
 *   离散键（播放/静音/Esc）忽略长按重复，方向键允许重复连续跳转。
 */
class OpenActivity : SpatialLaunchActivity() {

    private var backCallback: OnBackInvokedCallback? = null

    /** 媒体选择：照片 + 视频。 */
    private val mediaDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            retainReadGrant(uri)
            controller().openExternal(uri.toString(), media = true)
        }

    /** 深度图选择：仅图片（宽高比校验在控制器内）。 */
    private val depthDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            retainReadGrant(uri)
            controller().openExternal(uri.toString(), media = false)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller().attach()
        registerBackCallback()
        acceptMediaIntent(intent, restoring = savedInstanceState != null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 仅当 intent 通过单文档 / 类型校验时才替换当前 intent，避免畸形 parcel
        // 把后续 onResume / 重建路径带到无效 action。
        if (acceptMediaIntent(intent, restoring = false)) {
            setIntent(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        controller().resume()
    }

    override fun onPause() {
        controller().pause()
        super.onPause()
    }

    override fun onDestroy() {
        backCallback?.let { callback ->
            runCatching {
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
            }
        }
        backCallback = null
        controller().detach()
        super.onDestroy()
    }

    /**
     * 物理键盘 / 手柄键盘事件路由。Compose 焦点链已消费的按键（如聚焦滑块时
     * 滑块自身处理方向键）不会走到这里；走到这里的按键经纯策略矩阵判定，
     * 路由返回 true 即消费，否则交系统默认链。
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val allowRepeat = keyCode == KeyCodes.KEYCODE_DPAD_LEFT ||
            keyCode == KeyCodes.KEYCODE_DPAD_RIGHT
        if (allowRepeat || event.repeatCount == 0) {
            val controller = controller()
            val consumed = PlayerKeyRouting.routeAndApply(
                keyCode = keyCode,
                shift = event.isShiftPressed,
                state = controller.state.value,
                controller = controller,
            )
            if (consumed) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /** W1 全宽「打开文件」CTA 调用；launch 异常置控制器错误态而非崩溃。 */
    fun pickMedia() {
        runCatching { mediaDocumentLauncher.launch(MEDIA_MIME_TYPES) }
            .onFailure { controller().reportPickerLaunchFailed() }
    }

    /** 调整面板 / 深度档调用：选择外部灰度深度图。 */
    fun pickDepth() {
        runCatching { depthDocumentLauncher.launch(DEPTH_MIME_TYPES) }
            .onFailure { controller().reportPickerLaunchFailed() }
    }

    private fun controller() = (application as OpenApplication).controller

    /**
     * 解析并接受 VIEW / SEND 媒体 intent（纯解析逻辑在 [OpenMediaLaunch]，
     * 与 vendored stereo-viewer 同一实现）。
     * @return true 表示 intent 是一个被接受的单媒体文档。
     */
    private fun acceptMediaIntent(intent: Intent?, restoring: Boolean): Boolean {
        val state = controller().state.value
        val launch = resolveMediaLaunch(intent, restoring, state.uri != null) ?: return false
        retainReadGrant(launch.uri)
        controller().openExternal(launch.uri.toString(), media = true)
        return true
    }

    /** 对 SAF / intent 文档尝试持久化只读授权；provider 不授予持久权限时静默跳过。 */
    private fun retainReadGrant(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    /** 注册 Android 13+ 预测式返回回调（minSdk 35，设备必然支持）。 */
    private fun registerBackCallback() {
        val callback = OnBackInvokedCallback {
            val controller = controller()
            if (controller.handleBack()) {
                return@OnBackInvokedCallback
            }
            val app = application as? OpenApplication
            val hook = app?.closePlayerWindowHook
            if (controller.state.value.playerWindowOpen && hook != null) {
                hook()
            } else {
                finish()
            }
        }
        backCallback = callback
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            callback,
        )
    }

    companion object {
        val MEDIA_MIME_TYPES: Array<String> = arrayOf("image/*", "video/*")
        val DEPTH_MIME_TYPES: Array<String> = arrayOf("image/*")
    }
}

/** 从 Compose LocalContext（可能是 ContextWrapper 链）找到 [OpenActivity]。 */
fun Context.findOpenActivity(): OpenActivity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is OpenActivity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? OpenActivity
}
