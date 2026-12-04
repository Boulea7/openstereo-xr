package io.github.boulea7.openstereo.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.app.Phase
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.i18n.OpenCopyEn
import io.github.boulea7.openstereo.i18n.OpenCopyZh
import io.github.boulea7.openstereo.spatial.LocalOpenHapticPort
import io.github.boulea7.openstereo.spatial.NoopOpenHaptics
import io.github.boulea7.openstereo.ui.LocalOpenPicker
import io.github.boulea7.openstereo.ui.legal.LegalScreen
import io.github.boulea7.openstereo.ui.legal.OpenLegalDoc
import io.github.boulea7.openstereo.ui.legal.OpenLegalTextLoader
import io.github.boulea7.openstereo.ui.player.AdjustActions
import io.github.boulea7.openstereo.ui.player.AdjustContent
import io.github.boulea7.openstereo.ui.settings.SettingsContent

/**
 * WP7 Roborazzi 确定性夹具：直接构造 [OpenState] 与双语 [OpenCopy]，
 * 渲染真实的 [AdjustContent] / [SettingsContent] / [LegalScreen] 树，
 * 不挂载 PICO Subwindow / Spatial 宿主、不启动控制器 / 解码器 / 模型。
 *
 * 调整面板 400dp 宽；视口高度按各状态实测最低内容像素取（最高的
 * map_aspect 帧约 1120dp 内容），用 460x1150dp（xhdpi → 920x2300 PNG）
 * 保证整面板（模式 / 模型回执 / 滑块 / 预设 / 对比 / 开关 / 深度图区 +
 * 错误条 / 移除钮）一帧无裁剪，且不留大段空白。设置主页用 460x820dp，
 * 法律列表用 460x520dp。
 */
object AdjustScreenshotFixtures {

    /** 调整 Subwindow 内容帧：400dp 面板 + 边距 + 按最高状态标定的视口。 */
    const val ADJUST_QUALIFIERS = "w460dp-h1150dp-xhdpi"

    /** 设置 Subwindow 新帧（含版本行 / 源码入口；英文语言行折两行）。 */
    const val SETTINGS_QUALIFIERS = "w460dp-h820dp-xhdpi"

    /** 法律许可列表帧（四份文档标题完整折行）。 */
    const val LEGAL_QUALIFIERS = "w460dp-h520dp-xhdpi"

    fun zhCopy(): OpenCopy = OpenCopyZh
    fun enCopy(): OpenCopy = OpenCopyEn

    /** 常规图片调整帧（中文）：QUICK、强度 45%、模型门禁可用。 */
    fun adjustZhState(): OpenState = OpenState(
        phase = Phase.READY,
        title = OpenCopyZh.samplePhotoName,
        uri = "android.resource://io.github.boulea7.openstereo/raw/sample_photo",
        isVideo = false,
        guideDismissed = true,
        conversionEnabled = true,
        strength = 0.45f,
        swapped = false,
        previewPair = false,
        comparing = false,
        depthMode = DepthMode.QUICK,
        modelBackend = null,
        lastInferenceMs = null,
        highContrast = false,
        pairWidth = 2048,
        pairHeight = 768,
    )

    /** 同帧英文（文件名用拉丁名，避免英文帧混入中文元数据）。 */
    fun adjustEnState(): OpenState = adjustZhState().copy(
        title = OpenCopyEn.samplePhotoName,
        uri = "android.resource://io.github.boulea7.openstereo/raw/sample_photo",
    )

    /** 模型准备中：MODEL 档 + preparingModel 状态行。 */
    fun modelPreparingZhState(): OpenState = adjustZhState().copy(
        depthMode = DepthMode.MODEL,
        preparingModel = true,
    )

    /** 模型就绪回执：后端 + 单次推理 ms。 */
    fun modelReadyZhState(): OpenState = adjustZhState().copy(
        depthMode = DepthMode.MODEL,
        preparingModel = false,
        modelBackend = "GPU delegate",
        lastInferenceMs = 108L,
    )

    /** 模型门禁缺失 / 回退：MODEL 段禁用 + model_unavailable 错误条。 */
    fun modelUnavailableZhState(): OpenState = adjustZhState().copy(
        depthMode = DepthMode.QUICK,
        errorKey = "model_unavailable",
    )

    /** 深度图宽高比错误：MAP 档 + map_aspect 错误条 + 移除按钮。 */
    fun mapAspectZhState(): OpenState = adjustZhState().copy(
        depthMode = DepthMode.MAP,
        errorKey = "map_aspect",
    )

    /** 实底高对比面板帧。 */
    fun highContrastZhState(): OpenState = adjustZhState().copy(
        highContrast = true,
        swapped = true,
        previewPair = true,
    )

    /** 设置主页新帧：两个无障碍开关默认关。 */
    fun settingsZhState(): OpenState = OpenState(
        settingsOpen = true,
        highContrast = false,
        reduceMotion = false,
    )

    fun settingsEnState(): OpenState = settingsZhState()

    /** 记录动作的调整 actions（截图树装配验证；计数供测试断言）。 */
    class RecordingAdjustActions {
        var modeSelects = 0
            private set
        var liveStrengths = mutableListOf<Float>()
        var commits = 0
        var presets = mutableListOf<String>()
        var compares = 0
        var swaps = 0
        var pairs = 0
        var depthPicks = 0
        var mapRemoves = 0
        var closes = 0

        fun actions(): AdjustActions = AdjustActions(
            onSelectMode = { modeSelects++ },
            onStrengthLive = { liveStrengths.add(it) },
            onStrengthCommit = { commits++ },
            onPreset = { presets.add(it.name) },
            onToggleCompare = { compares++ },
            onToggleSwap = { swaps++ },
            onTogglePair = { pairs++ },
            onPickDepth = { depthPicks++ },
            onRemoveMap = { mapRemoves++ },
            onClose = { closes++ },
        )
    }

    /** 真实 [AdjustContent] 树 + 假 picker / NoopHaptics + 冷背景宿主。 */
    @Composable
    fun AdjustFrame(
        copy: OpenCopy,
        state: OpenState,
        modelAvailable: Boolean = true,
        actions: AdjustActions = AdjustActions(),
    ) {
        CompositionLocalProvider(
            LocalOpenPicker provides OpenScreenFixtures.FakeOpenPicker(),
            LocalOpenHapticPort provides NoopOpenHaptics,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(OpenScreenFixtures.CoolBackdrop)
                    .padding(12.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                AdjustContent(
                    state = state,
                    copy = copy,
                    modelAvailable = modelAvailable,
                    actions = actions,
                )
            }
        }
    }

    /** 真实 [SettingsContent] 树 + 冷背景宿主（含版本行 / 源码按钮）。 */
    @Composable
    fun SettingsFrame(copy: OpenCopy, state: OpenState) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OpenScreenFixtures.CoolBackdrop)
                .padding(12.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            SettingsContent(
                state = state,
                copy = copy,
                onHighContrast = {},
                onReduceMotion = {},
                onOpenLegal = {},
                onOpenPrivacy = {},
                onClose = {},
                onOpenSource = {},
            )
        }
    }

    /**
     * 真实 [LegalScreen] 列表树 + 确定性假加载器（文档清单来自
     * [io.github.boulea7.openstereo.ui.legal.OpenLegalDocs] 的四份 assets 路径；
     * 真实资产内容由 LegalAssetsTest / LegalAssetsGuardTest 断言）。
     */
    @Composable
    fun LegalFrame(copy: OpenCopy) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OpenScreenFixtures.CoolBackdrop)
                .padding(12.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            LegalScreen(
                copy = copy,
                loader = FakeLegalLoader,
                onBack = {},
            )
        }
    }

    /** 确定性法律文本加载器：四份文档返回非空占位全文（列表帧不展开正文）。 */
    object FakeLegalLoader : OpenLegalTextLoader {
        override fun documents(): List<OpenLegalDoc> =
            io.github.boulea7.openstereo.ui.legal.OpenLegalDocs.DOCUMENTS

        override fun load(assetPath: String): String =
            "Deterministic fixture text for $assetPath.\n\n" +
                "The bundled license texts are verified by LegalAssetsTest."
    }
}
