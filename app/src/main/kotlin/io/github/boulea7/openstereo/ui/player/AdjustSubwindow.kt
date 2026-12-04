package io.github.boulea7.openstereo.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.windows.Subwindow
import com.pico.spatial.ui.design.windows.SubwindowPlacement
import com.pico.spatial.ui.platform.ViewPoint
import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.core.StrengthPreset
import io.github.boulea7.openstereo.depth.DepthModelGate
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.stereo.SourceLayout
import io.github.boulea7.openstereo.spatial.HapticAction
import io.github.boulea7.openstereo.spatial.LocalOpenHapticPort
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.ui.LocalOpenPicker
import io.github.boulea7.openstereo.ui.openErrorText
import io.github.boulea7.openstereo.ui.components.OpenErrorBanner
import io.github.boulea7.openstereo.ui.components.OpenGhostButton
import io.github.boulea7.openstereo.ui.components.OpenIconButton
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenProgressRing
import io.github.boulea7.openstereo.ui.components.OpenSegmentOption
import io.github.boulea7.openstereo.ui.components.OpenSegmented
import io.github.boulea7.openstereo.ui.components.OpenSliderRow
import io.github.boulea7.openstereo.ui.components.OpenSwitchRow

/** 调整 Subwindow 固定宽度（dp）：与设置子窗同口径 380–400dp 窄面板。 */
const val ADJUST_PANEL_WIDTH_DP: Int = 400

/** 调整面板的全部用户动作（生产宿主接控制器 / picker；截图夹具传记录假实现）。 */
data class AdjustActions(
    val onSelectMode: (DepthMode) -> Unit = {},
    /** 滑块拖动中达到 ≥0.05 步长 / 键盘步长的实时强度（0..1）。 */
    val onStrengthLive: (Float) -> Unit = {},
    /** 松手 / 键盘提交后的持久化（强制检查点）。 */
    val onStrengthCommit: () -> Unit = {},
    val onPreset: (StrengthPreset) -> Unit = {},
    val onToggleCompare: () -> Unit = {},
    val onToggleSwap: () -> Unit = {},
    val onTogglePair: () -> Unit = {},
    /** 打开 SAF 深度图选择器（LocalOpenPicker → OpenActivity.pickDepth）。 */
    val onPickDepth: () -> Unit = {},
    val onRemoveMap: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onConversion: (Boolean) -> Unit = {},
    val onLayout: (SourceLayout?) -> Unit = {},
    val onConvergence: (Float) -> Unit = {},
    val onConvergenceCommit: () -> Unit = {},
    val onTemporalSmooth: (Boolean) -> Unit = {},
)

/**
 * W2 放映窗的右侧调整 Subwindow（WP7）：PICO Spatial [Subwindow] +
 * [SubwindowPlacement.Right]，跟随 Front/Left 视点；从 PlayerWindow 顶栏
 * 「调整」钮打开（控制器 `panelOpen`）。窄面板内全部内容纵向滚动，所有控件
 * ≥60dp 热区并带 contentDescription，且保留手柄 / 键盘等价路径。
 *
 * 纯内容树 [AdjustContent] 不含 Spatial 宿主，供 Roborazzi 直接渲染。
 */
@Composable
fun AdjustSubwindow(
    controller: OpenStereoController,
    onClose: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val copy = controller.copy
    val context = androidx.compose.ui.platform.LocalContext.current
    val picker = LocalOpenPicker.current
    // 模型资产门禁：构建期 staged 的 MiDaS 在 APK assets 中即可用；
    // 缺失时 MODEL 分段禁用并显示 model_unavailable，控制器路由也会回退。
    val modelAvailable = remember(context) {
        DepthModelGate.isAvailable(context.applicationContext)
    }
    val followPoints = remember { setOf(ViewPoint.Front, ViewPoint.Left) }

    Subwindow(
        followViewpoints = followPoints,
        placement = SubwindowPlacement.Right,
        focusable = true,
    ) {
        AdjustContent(
            state = state,
            copy = copy,
            modelAvailable = modelAvailable,
            actions = AdjustActions(
                onSelectMode = controller::setDepthMode,
                onStrengthLive = controller::setStrength,
                onStrengthCommit = controller::commitStrengthAdjustment,
                onPreset = controller::setPreset,
                onToggleCompare = controller::toggleCompare,
                onToggleSwap = controller::toggleSwap,
                onTogglePair = controller::togglePairPreview,
                onPickDepth = { picker.pickDepth() },
                onRemoveMap = controller::removeDepthMap,
                onClose = onClose,
                onConversion = controller::setConversionEnabled,
                onLayout = controller::setLayoutOverride,
                onConvergence = controller::setConvergence,
                onConvergenceCommit = controller::commitConvergence,
                onTemporalSmooth = controller::setTemporalSmooth,
            ),
        )
    }
}

/**
 * 调整面板纯内容树（截图测试直接渲染本函数）：
 * 标题栏 → 错误横幅（map_aspect / model_unavailable 等）→
 * 深度模式分段（快速 / 模型，模型门禁禁用）+ 模型状态行 →
 * 强度滑块（0–100%，默认 45，≥0.05 实时、松手持久、方向键 ±1/Shift ±5）+
 * 三预设 chips 双向同步 → 对比原图/恢复立体 → 交换双眼 / 左右对照开关 →
 * 图片专属深度图区（选择 / 更换 / 移除；视频禁用并提示 map_only_photo）。
 */
@Composable
fun AdjustContent(
    state: OpenState,
    copy: OpenCopy,
    modelAvailable: Boolean,
    actions: AdjustActions,
    modifier: Modifier = Modifier,
) {
    val panel = remember { AdjustPanelState(initialStrength = state.strength) }
    var sliderValue by remember { mutableStateOf(state.strength) }
    val haptics = LocalOpenHapticPort.current

    // 控制器权威状态回流（预设 / 对比 / 恢复 / 模式回退）；拖拽中不覆盖本地预览。
    LaunchedEffect(state.strength, state.comparing, state.swapped, state.previewPair) {
        panel.syncFromController(
            strength = state.strength,
            comparing = state.comparing,
            swapped = state.swapped,
            pairPreview = state.previewPair,
        )
        if (!panel.dragging) sliderValue = state.strength
    }

    // WP8：错误回执（map_aspect / model_unavailable 等）走 HapticPolicy 的
    // MAP_ERROR 刻意模式；截图树注入 NoopOpenHaptics，生产为 SpatialOpenHaptics。
    LaunchedEffect(state.errorKey) {
        if (!state.errorKey.isNullOrBlank()) {
            haptics.cue(HapticAction.MAP_ERROR)
        }
    }

    Column(
        modifier = modifier
            .width(ADJUST_PANEL_WIDTH_DP.dp)
            .fillMaxHeight()
            .openGlassSurface(
                shape = RoundedCornerShape(OpenTokens.RadiusWindow),
                fill = OpenTokens.GlassElevated,
                opaque = state.highContrast,
            )
            .padding(OpenTokens.WindowPadding),
        verticalArrangement = Arrangement.spacedBy(OpenTokens.GapMin),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = copy.adjust,
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            OpenIconButton(
                icon = OpenIcons.Close,
                contentDescription = copy.closeDesc,
                onClick = {
                    haptics.commitPinch()
                    actions.onClose()
                },
                iconSize = 22,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(OpenTokens.GapMin),
        ) {
            openErrorText(state.errorKey, copy)?.let { errorText ->
                OpenErrorBanner(text = errorText)
            }

            AdjustGroupCard(title = copy.aiConversion) { AiAdjustControls(state, copy, actions) }

            if (state.converting) AdjustGroupCard(title = copy.depthMode) {
                OpenSegmented<DepthMode>(
                    options = listOf(
                        OpenSegmentOption(
                            value = DepthMode.QUICK,
                            label = copy.depthQuick,
                            contentDescription = copy.depthQuick,
                        ),
                        OpenSegmentOption(
                            value = DepthMode.MODEL,
                            label = copy.depthModel,
                            contentDescription = copy.depthModel,
                            enabled = modelAvailable,
                        ),
                    ),
                    selected = state.depthMode,
                    onSelect = { mode ->
                        haptics.confirmSelection()
                        actions.onSelectMode(mode)
                    },
                    groupContentDescription = copy.depthMode,
                )

                ModelStatusRow(
                    state = state,
                    copy = copy,
                    modelAvailable = modelAvailable,
                )
            }

            if (state.converting) AdjustGroupCard(title = copy.strength) {
                OpenSliderRow(
                    label = copy.strength,
                    value = sliderValue,
                    range = 0f..1f,
                    valueText = copy.strengthPercent(AdjustPanelState.percentOf(sliderValue)),
                    onValueChange = { value ->
                        sliderValue = value
                        panel.beginDragOrUpdate(value)?.let(actions.onStrengthLive)
                    },
                    onValueChangeFinished = {
                        panel.finishDrag()?.let { final ->
                            sliderValue = final
                            actions.onStrengthLive(final)
                        }
                        haptics.commitPinch()
                        actions.onStrengthCommit()
                    },
                    onKeyAdjust = { deltaRatio, _ ->
                        val next = panel.keyStep(deltaRatio)
                        sliderValue = next
                        actions.onStrengthLive(next)
                        haptics.commitPinch()
                        actions.onStrengthCommit()
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(OpenTokens.GapMin),
                ) {
                    PresetChip(
                        label = copy.presetComfort,
                        selected = state.strength == StrengthPreset.COMFORT.strength ||
                            AdjustPanelState.percentOf(sliderValue) == 30,
                        onClick = {
                            val value = panel.selectPreset(StrengthPreset.COMFORT)
                            sliderValue = value
                            haptics.confirmSelection()
                            actions.onPreset(StrengthPreset.COMFORT)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PresetChip(
                        label = copy.presetStandard,
                        selected = AdjustPanelState.percentOf(sliderValue) == 45,
                        onClick = {
                            val value = panel.selectPreset(StrengthPreset.STANDARD)
                            sliderValue = value
                            haptics.confirmSelection()
                            actions.onPreset(StrengthPreset.STANDARD)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PresetChip(
                        label = copy.presetStrong,
                        selected = AdjustPanelState.percentOf(sliderValue) == 80,
                        onClick = {
                            val value = panel.selectPreset(StrengthPreset.STRONG)
                            sliderValue = value
                            haptics.confirmSelection()
                            actions.onPreset(StrengthPreset.STRONG)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                OpenGhostButton(
                    text = if (state.comparing) copy.restoreStereo else copy.compareOriginal,
                    onClick = {
                        val shown = panel.toggleCompare()
                        sliderValue = shown
                        haptics.confirmSelection()
                        actions.onToggleCompare()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentDescription = if (state.comparing) copy.restoreStereo else copy.compareOriginal,
                )
            }

            AdjustGroupCard(title = copy.eyeViewGroup) {
                OpenSwitchRow(
                    label = copy.swapEyes,
                    checked = state.swapped,
                    onCheckedChange = {
                        haptics.confirmSelection()
                        actions.onToggleSwap()
                    },
                    semanticsDescription = copy.swapDesc(
                        if (state.swapped) copy.onState else copy.offState,
                    ),
                )
                OpenSwitchRow(
                    label = copy.pairPreview,
                    checked = state.previewPair,
                    onCheckedChange = {
                        haptics.confirmSelection()
                        actions.onTogglePair()
                    },
                    semanticsDescription = copy.pairDesc(
                        if (state.previewPair) copy.onState else copy.offState,
                    ),
                )
            }

            if (state.converting) AdjustGroupCard(title = copy.depthMap) {
                if (state.isVideo) {
                    Text(
                        text = copy.mapOnlyPhoto,
                        fontSize = OpenTokens.MetaSize,
                        fontWeight = OpenTokens.WeightMedium,
                        color = OpenTokens.Ink3,
                    )
                    OpenGhostButton(
                        text = copy.mapPick,
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = OpenIcons.Photo,
                        contentDescription = copy.mapOnlyPhoto,
                    )
                } else {
                    val mapActive = state.depthMode == DepthMode.MAP
                    OpenGhostButton(
                        text = if (mapActive) copy.mapReplace else copy.mapPick,
                        onClick = {
                            haptics.commitPinch()
                            actions.onPickDepth()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = OpenIcons.Photo,
                        contentDescription = if (mapActive) copy.mapReplace else copy.mapPick,
                    )
                    if (mapActive) {
                        OpenGhostButton(
                            text = copy.mapRemove,
                            onClick = {
                                haptics.destructiveConfirm()
                                actions.onRemoveMap()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            leadingIcon = OpenIcons.Close,
                            danger = true,
                            contentDescription = copy.mapRemove,
                        )
                    }
                }
            }
        }
    }
}

/** 模型档状态行：准备中进度 + 后端 / 推理 ms 回执；门禁缺失给原因。 */
@Composable
private fun ModelStatusRow(
    state: OpenState,
    copy: OpenCopy,
    modelAvailable: Boolean,
) {
    if (!modelAvailable) {
        Text(
            text = copy.modelUnavailable,
            fontSize = OpenTokens.MetaSize,
            fontWeight = OpenTokens.WeightMedium,
            color = OpenTokens.Danger,
        )
        return
    }
    if (state.depthMode != DepthMode.MODEL) return

    if (state.preparingModel) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = OpenTokens.Space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
        ) {
            OpenProgressRing(size = 26.dp)
            Text(
                text = copy.preparingModel,
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightMedium,
                color = OpenTokens.Ink2,
            )
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = OpenTokens.Space4),
            verticalArrangement = Arrangement.spacedBy(OpenTokens.Space4),
        ) {
            state.modelBackend?.takeIf { it.isNotBlank() }?.let { backend ->
                Text(
                    text = copy.backendLabel(backend),
                    fontSize = OpenTokens.MetaSize,
                    fontWeight = OpenTokens.WeightSemibold,
                    color = OpenTokens.CyanStrong,
                )
            }
            state.lastInferenceMs?.let { ms ->
                Text(
                    text = copy.inferenceMsLabel(ms),
                    fontSize = OpenTokens.MetaSize,
                    fontWeight = OpenTokens.WeightRegular,
                    color = OpenTokens.Ink3,
                )
            }
        }
    }
}

/** 调整面板分组内卡（与 SettingsGroupCard 同一视觉配方）。 */
@Composable
private fun AdjustGroupCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .openGlassSurface(
                shape = RoundedCornerShape(OpenTokens.RadiusPanel),
                fill = OpenTokens.GlassCard,
                elevation = OpenTokens.ShadowPanelElevation,
            )
            .padding(OpenTokens.Space16),
        verticalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
    ) {
        Text(
            text = title,
            fontSize = OpenTokens.MetaSize,
            fontWeight = OpenTokens.WeightBold,
            color = OpenTokens.CyanStrong,
        )
        content()
    }
}

/**
 * 三档预设 chip：≥60dp 高热区、Role.Button + selected 语义；
 * A check mark identifies the selected preset on the white glass fill.
 */
@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = OpenTokens.HitMin)
            .sizeIn(minWidth = 60.dp)
            .clip(RoundedCornerShape(OpenTokens.RadiusPill))
            .background(if (selected) OpenTokens.GlassElevated else OpenTokens.GlassPill)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                contentDescription = label
            }
            .padding(horizontal = OpenTokens.Space8, vertical = OpenTokens.Space8),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (selected) "✓ $label" else label,
            fontSize = OpenTokens.MetaSize,
            fontWeight = OpenTokens.WeightSemibold,
            color = if (selected) OpenTokens.CyanStrong else OpenTokens.Ink1,
            // 英文标签（如 "Standard 45%"）在 400dp 窄面板三等分 chip 内允许
            // 按空格折成两行，绝不省略号截断；语义 contentDescription 仍是完整标签。
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** 滑块输入统一入口：首次值走 beginDrag，后续走 updateDrag 的 ≥0.05 节流。 */
private fun AdjustPanelState.beginDragOrUpdate(value: Float): Float? =
    if (dragging) updateDrag(value) else beginDrag(value)
