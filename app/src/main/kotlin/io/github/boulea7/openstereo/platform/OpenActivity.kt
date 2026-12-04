package io.github.boulea7.openstereo.platform

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import io.github.boulea7.openstereo.OpenApplication

/**
 * Spatial launcher activity for OpenStereo (PICO Spatial SDK 6.3.4
 * [SpatialLaunchActivity], a FragmentActivity subclass).
 *
 * Manifest declares the MAIN/LAUNCHER entry plus VIEW/SEND intent filters for
 * content-backed image and video MIME types and the eight configChanges so
 * rotation / density / uiMode changes never recreate the window graph.
 *
 * WP5：注册两个 SAF [ActivityResultContracts.OpenDocument] launcher——
 * 媒体（image 与 video 的 MIME 通配）与外部深度图（image 通配）；W1 主 CTA 经
 * `LocalOpenPicker` 调到 [pickMedia] / [pickDepth]。选中后尝试取持久读授权
 * （失败不阻断，恢复卡会按授权状态提示 uri_expired），再交控制器。
 *
 * WP6 在此基础上补 onCreate attach + VIEW/SEND intent、onNewIntent、
 * 生命周期 resume/pause/detach、OnBackInvoked 与 onKeyDown 键盘路由。
 */
class OpenActivity : SpatialLaunchActivity() {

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

    /** 对 SAF 文档尝试持久化只读授权；provider 不授予持久权限时静默跳过。 */
    private fun retainReadGrant(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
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
