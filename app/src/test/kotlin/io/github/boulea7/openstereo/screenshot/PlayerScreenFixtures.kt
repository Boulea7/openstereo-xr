package io.github.boulea7.openstereo.screenshot

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.app.Phase
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.i18n.OpenCopyEn
import io.github.boulea7.openstereo.i18n.OpenCopyZh
import io.github.boulea7.openstereo.ui.player.PlayerActions
import io.github.boulea7.openstereo.ui.player.PlayerScreenContent
import kotlin.math.abs
import kotlin.math.sin

/**
 * WP6 Roborazzi 确定性夹具：直接构造 W2 [OpenState] 与自制 SBS [Bitmap]，
 * 渲染真实的 [PlayerScreenContent] 树（顶栏 / 舞台 StereoSurface 平面对照路径 /
 * 错误横幅 / PlaybackBar），不挂载 Spatial 窗口宿主、不启动 Activity /
 * 控制器 / 解码器 / 音频。
 *
 * W2 窗口 1180x860dp（OpenStereoApp WindowContainer），xhdpi density=2 →
 * PNG IHDR 2360x1720。位图用显式 ARGB 像素数组构造（与生产
 * `RenderedPair.toSbsBitmap()` 同一 `Bitmap.createBitmap(pixels, w, h, …)`
 * 路径），不依赖 Canvas/Paint 的 Robolectric 阴影。
 */
object PlayerScreenFixtures {

    /** W2 player WindowContainer 1180x860dp。 */
    const val W2_QUALIFIERS = "w1180dp-h860dp-xhdpi"

    const val W2_PNG_WIDTH = 2360
    const val W2_PNG_HEIGHT = 1720

    private const val VIDEO_DURATION_MS = 120_000L

    /** 常规播放帧（中文）：视频播放中、有音轨、快速估深、24fps 回执、平面对照开。 */
    fun playerQuickZh(): OpenState = OpenState(
        phase = Phase.PLAYING,
        title = "山间旅行.mp4",
        uri = "content://com.android.providers.media.documents/document/video%3A1024",
        isVideo = true,
        durationMs = VIDEO_DURATION_MS,
        positionMs = 37_000L,
        playing = true,
        muted = false,
        hasAudioTrack = true,
        previewPair = true,
        depthMode = DepthMode.QUICK,
        modelBackend = null,
        fps = 24f,
        loading = false,
        preparingModel = false,
        errorKey = null,
        frameEpoch = 7L,
        pairWidth = 960,
        pairHeight = 270,
    )

    /** 同帧英文（文件名用拉丁名，避免英文帧里混入中文元数据）。 */
    fun playerQuickEn(): OpenState = playerQuickZh().copy(
        title = "Mountain trip.mp4",
        uri = "content://com.android.providers.media.documents/document/video%3A2048",
    )

    /** 播放条拖拽接缝：暂停态 + 本地比例 0.62（气泡 01:14、拇指 62%）。 */
    fun barDragState(): OpenState = playerQuickZh().copy(
        phase = Phase.PAUSED,
        playing = false,
        positionMs = 42_000L,
    )

    /** 音频中断横幅：暂停 + audio_interrupted 错误键 + 音轨存在。 */
    fun audioInterruptedState(): OpenState = playerQuickZh().copy(
        phase = Phase.PAUSED,
        playing = false,
        positionMs = 58_000L,
        audioInterrupted = true,
        errorKey = "audio_interrupted",
    )

    /** 左右对照检查帧：暂停在 12s，配高对比棋盘 SBS 位图。 */
    fun pairPreviewState(): OpenState = playerQuickZh().copy(
        phase = Phase.PAUSED,
        playing = false,
        positionMs = 12_000L,
        fps = 0f,
    )

    fun zhCopy(): OpenCopy = OpenCopyZh
    fun enCopy(): OpenCopy = OpenCopyEn

    /**
     * 自制风景 SBS 位图：整幅 960x270（单眼 480x270，16:9）。
     * 天空渐变 + 暖阳 + 远山 + 沙地 + 近景树影；左右半幅的近景层做
     * 水平视差位移，中间留接缝，保证截图里能看出是一对左右画面而非纯色块。
     */
    fun sceneSbsBitmap(): Bitmap {
        val eyeW = 480
        val h = 270
        val pairW = eyeW * 2
        val pixels = IntArray(pairW * h)
        for (eye in 0..1) {
            // 近景树在左右眼的视差位移（左半 / 右半内容不同）。
            val nearShift = if (eye == 0) -16 else 16
            for (y in 0 until h) {
                for (x in 0 until eyeW) {
                    val color = scenePixel(x, y, nearShift)
                    pixels[y * pairW + eye * eyeW + x] = color
                }
            }
        }
        return Bitmap.createBitmap(pixels, pairW, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * 高对比棋盘对照位图：整幅 480x240（单眼 240x240）。
     * 左眼青/白棋盘、右眼琥珀/白棋盘，中央 2px 冷墨接缝，用于
     * real-w2-pair 帧验证 previewPair 普通 Image 路径与比例。
     */
    fun pairCheckBitmap(): Bitmap {
        val eye = 240
        val h = 240
        val pairW = eye * 2
        val cell = 30
        val pixels = IntArray(pairW * h)
        val cyanA = 0xFF4CC9F0.toInt()
        val cyanB = 0xFFFFFFFF.toInt()
        val amberA = 0xFFFFB454.toInt()
        val amberB = 0xFFFFFFFF.toInt()
        val seam = 0xFF10202E.toInt()
        for (y in 0 until h) {
            for (x in 0 until pairW) {
                val leftEye = x < eye
                val localX = if (leftEye) x else x - eye
                val checker = ((localX / cell) + (y / cell)) % 2 == 0
                var color = if (leftEye) {
                    if (checker) cyanA else cyanB
                } else {
                    if (checker) amberA else amberB
                }
                // 中央接缝（跨在两眼中线上）。
                if (abs(x - eye) <= 1) color = seam
                pixels[y * pairW + x] = color
            }
        }
        return Bitmap.createBitmap(pixels, pairW, h, Bitmap.Config.ARGB_8888)
    }

    /** 确定性风景像素（ARGB）；所有几何用整数 / 简单正弦，无随机。 */
    private fun scenePixel(x: Int, y: Int, nearShift: Int): Int {
        // 近景树影 / 岩石先判定（最前景，带视差），命中即覆盖背景。
        val treeX = 108 + nearShift
        val trunk = x in (treeX - 5)..(treeX + 5) && y in 150..252
        val canopy = circleHit(x, y, treeX, 150, 46) ||
            circleHit(x, y, treeX - 26, 178, 34) ||
            circleHit(x, y, treeX + 28, 180, 36)
        val rockX = 392 - nearShift
        val rock = circleHit(x, y, rockX, 246, 26)
        if (trunk) return argb(0xFF, 0x4A, 0x35, 0x22)
        if (canopy) return argb(0xFF, 0x2F, 0x4A, 0x3A)
        if (rock) return argb(0xFF, 0x5C, 0x66, 0x70)

        // 天空：y 0..150 由冷蓝过渡到暖地平线。
        if (y < 150) {
            val t = y / 150f
            val top = intArrayOf(0x8E, 0xC9, 0xE8)
            val horizon = intArrayOf(0xFD, 0xE8, 0xC8)
            return argb(
                0xFF,
                lerp(top[0], horizon[0], t),
                lerp(top[1], horizon[1], t),
                lerp(top[2], horizon[2], t),
            )
        }
        // 太阳（远景，无视差）：圆心 (360, 92) r=30 + 光晕。
        val sunDx = x - 360
        val sunDy = y - 92
        val sunDist = kotlin.math.sqrt((sunDx * sunDx + sunDy * sunDy).toFloat())
        if (sunDist <= 30f) return argb(0xFF, 0xFF, 0xD1, 0x66)
        if (sunDist <= 46f) return argb(0xCC, 0xFF, 0xE3, 0xA8)

        // 远山脊线（中景，轻微视差 4px）。
        val ridgeShift = nearShift / 4
        val ridgeY = (158 + 26 * sin((x + ridgeShift) * 0.021) + 14 * sin((x + ridgeShift) * 0.053)).toInt()
        if (y in 150..196 && y >= ridgeY) {
            return argb(0xFF, 0x7A, 0x93, 0xA8)
        }
        // 沙地：y 196..270 暖沙渐变。
        val gt = ((y - 196) / 74f).coerceIn(0f, 1f)
        return argb(
            0xFF,
            lerp(0xC9, 0x8A, gt),
            lerp(0xA6, 0x6A, gt),
            lerp(0x6B, 0x3F, gt),
        )
    }

    private fun circleHit(x: Int, y: Int, cx: Int, cy: Int, r: Int): Boolean {
        val dx = x - cx
        val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }

    private fun lerp(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).toInt().coerceIn(0, 255)

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    /** W2 真实 [PlayerScreenContent] 树 + 冷背景宿主（无 Spatial 宿主 / 控制器）。 */
    @Composable
    fun PlayerFrame(
        copy: OpenCopy,
        state: OpenState,
        bitmap: Bitmap?,
        initialDragRatio: Float? = null,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(OpenScreenFixtures.CoolBackdrop)) {
            PlayerScreenContent(
                state = state,
                copy = copy,
                frame = bitmap,
                actions = PlayerActions(),
                initialDragRatio = initialDragRatio,
            )
        }
    }
}
