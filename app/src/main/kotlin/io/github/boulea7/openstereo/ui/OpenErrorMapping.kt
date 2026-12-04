package io.github.boulea7.openstereo.ui

import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.i18n.OpenCopy

/**
 * 控制器蛇形错误键 → 双语文案的唯一映射（WP5/WP6 库窗与放映窗共用）。
 * 未知键回落到 [OpenCopy.mediaUnreadable]，保证任何错误态都有可读文案。
 */
fun openErrorText(errorKey: String?, copy: OpenCopy): String? = when (errorKey) {
    null -> null
    OpenStereoController.ERR_MEDIA_UNREADABLE -> copy.mediaUnreadable
    OpenStereoController.ERR_FRAME_LIMIT -> copy.frameLimit
    OpenStereoController.ERR_URI_EXPIRED -> copy.uriExpired
    OpenStereoController.ERR_MODEL_UNAVAILABLE -> copy.modelUnavailable
    OpenStereoController.ERR_MAP_ASPECT -> copy.mapAspect
    OpenStereoController.ERR_AUDIO_FAILED -> copy.audioFailed
    OpenStereoController.ERR_AUDIO_INTERRUPTED -> copy.audioInterrupted
    else -> copy.mediaUnreadable
}
