package io.github.boulea7.openstereo.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.app.Phase
import io.github.boulea7.openstereo.app.SampleKind
import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.i18n.OpenCopyEn
import io.github.boulea7.openstereo.i18n.OpenCopyZh
import io.github.boulea7.openstereo.ui.LocalOpenHaptics
import io.github.boulea7.openstereo.ui.LocalOpenPicker
import io.github.boulea7.openstereo.ui.OpenHaptics
import io.github.boulea7.openstereo.ui.OpenPicker
import io.github.boulea7.openstereo.ui.library.LibraryScreen
import io.github.boulea7.openstereo.ui.library.OpenLibraryActions
import io.github.boulea7.openstereo.ui.settings.SettingsContent

/**
 * WP5 Roborazzi 确定性夹具：直接构造 [OpenState] 与双语 [OpenCopy]，
 * 注入假 [OpenPicker] / [OpenHaptics]，渲染真实的内部树
 * （[LibraryScreen] / [SettingsContent]），不挂载 Spatial 窗口宿主、
 * 不启动 Activity / 控制器 / 解码器。
 *
 * 面板 dp 与 AndroidManifest / OpenStereoApp 一致，Robolectric qualifiers
 * 用 xhdpi（density 2），PNG 像素 = dp × 2。
 */
object OpenScreenFixtures {

    /** W1 MainPlanarWindow 1040x740dp（Manifest meta）。 */
    const val W1_QUALIFIERS = "w1040dp-h740dp-xhdpi"

    /** 恢复卡 + 引导同框需要更高的滚动视口（内容场景帧，非窗口尺寸断言）。 */
    const val W1_TALL_QUALIFIERS = "w1040dp-h940dp-xhdpi"

    /** 设置 Subwindow 380dp 面板 + 边距。 */
    const val SETTINGS_QUALIFIERS = "w420dp-h900dp-xhdpi"

    /** 冷调房间/纸面背景替身：让 86% 白玻璃的光边、打光与冷墨阴影可见。 */
    val CoolBackdrop: Brush = Brush.verticalGradient(
        colors = listOf(Color(0xFFDCE9F2), Color(0xFFEEF5FA), Color(0xFFF8FBFE)),
    )

    /** 常规 W1 库帧：引导已关、无恢复卡、已有样片源（隐藏空态），三样张片可见。 */
    fun libraryState(): OpenState = OpenState(
        phase = Phase.READY,
        title = OpenCopyZh.samplePhotoName,
        uri = "android.resource://io.github.boulea7.openstereo/raw/sample_photo",
        isVideo = false,
        guideDismissed = true,
    )

    /** 恢复卡 + 首启引导同框：带一条确定性视频恢复记录，引导未关闭。 */
    fun resumeGuideState(): OpenState {
        val entry = OpenResumeEntry(
            uri = "content://com.android.providers.media.documents/document/video%3A1024",
            title = "山间旅行.mp4",
            isVideo = true,
            durationMs = 240_000L,
            positionMs = 42_000L,
            strength = 0.45f,
            guideDismissed = false,
        )
        return OpenState(
            phase = Phase.PAUSED,
            title = entry.title,
            uri = entry.uri,
            isVideo = true,
            durationMs = entry.durationMs,
            positionMs = entry.positionMs,
            playing = false,
            guideDismissed = false,
            resume = entry,
        )
    }

    /** 空态 + 媒体不可读错误横幅：本会话无媒体、引导已关。 */
    fun emptyErrorState(): OpenState = OpenState(
        phase = Phase.ERROR,
        loading = false,
        uri = null,
        guideDismissed = true,
        errorKey = "media_unreadable",
    )

    /** 设置 Subwindow 主页：两个开关默认关（白玻璃），设置窗打开。 */
    fun settingsState(): OpenState = OpenState(
        settingsOpen = true,
        highContrast = false,
        reduceMotion = false,
    )

    fun zhCopy(): OpenCopy = OpenCopyZh
    fun enCopy(): OpenCopy = OpenCopyEn

    /** 记录调用次数的假 picker（任务书要求测试传假）。 */
    class FakeOpenPicker : OpenPicker {
        var mediaPicks: Int = 0
            private set
        var depthPicks: Int = 0
            private set

        override fun pickMedia() {
            mediaPicks++
        }

        override fun pickDepth() {
            depthPicks++
        }
    }

    /** NoopHaptics：截图树不触发任何触觉 / 音效。 */
    object NoopHaptics : OpenHaptics {
        override fun tap() = Unit
        override fun confirm() = Unit
    }

    /** 记录全部动作的 W1 actions（默认空实现 + 计数器）。 */
    class RecordingLibraryActions {
        var sampleOpens: Int = 0
            private set
        var lastSample: SampleKind? = null
            private set
        var resumeOpens: Int = 0
            private set
        var resumeDismissals: Int = 0
            private set
        var guideDismissals: Int = 0
            private set
        var settingsOpens: Int = 0
            private set

        fun actions(): OpenLibraryActions = OpenLibraryActions(
            onOpenSample = { kind ->
                sampleOpens++
                lastSample = kind
            },
            onResume = { resumeOpens++ },
            onDismissResume = { resumeDismissals++ },
            onDismissGuide = { guideDismissals++ },
            onOpenSettings = { settingsOpens++ },
        )
    }

    /** W1 真实 LibraryScreen 树 + 假 picker / NoopHaptics + 冷背景宿主。 */
    @Composable
    fun LibraryFrame(
        copy: OpenCopy,
        state: OpenState,
        actions: OpenLibraryActions,
        picker: OpenPicker = FakeOpenPicker(),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalOpenPicker provides picker,
            LocalOpenHaptics provides NoopHaptics,
        ) {
            Box(modifier = Modifier.fillMaxSize().background(CoolBackdrop)) {
                LibraryScreen(state = state, copy = copy, actions = actions)
            }
        }
    }

    /** 设置主页真实 SettingsContent 树 + 冷背景宿主（不含原生 Subwindow）。 */
    @Composable
    fun SettingsFrame(copy: OpenCopy, state: OpenState) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CoolBackdrop)
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            SettingsContent(
                state = state,
                copy = copy,
                onHighContrast = {},
                onReduceMotion = {},
                onOpenLegal = {},
                onOpenPrivacy = {},
                onClose = {},
            )
        }
    }
}
