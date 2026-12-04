package io.github.boulea7.openstereo.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import io.github.boulea7.openstereo.OpenApplication
import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.platform.findOpenActivity
import io.github.boulea7.openstereo.spatial.LocalOpenHapticPort
import io.github.boulea7.openstereo.spatial.rememberOpenHaptics
import io.github.boulea7.openstereo.stereo.StereoSurface
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.ui.LocalOpenPicker
import io.github.boulea7.openstereo.ui.OpenPicker
import io.github.boulea7.openstereo.ui.openErrorText
import io.github.boulea7.openstereo.ui.components.OpenBadge
import io.github.boulea7.openstereo.ui.components.OpenErrorBanner
import io.github.boulea7.openstereo.ui.components.OpenGlassCard
import io.github.boulea7.openstereo.ui.components.OpenGhostButton
import io.github.boulea7.openstereo.ui.components.OpenIconButton
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenProgressRing

/** W2 放映窗的全部用户动作（生产宿主接控制器；截图夹具传 no-op）。 */
data class PlayerActions(
    val onTogglePlay: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onToggleMute: () -> Unit = {},
    val onSwap: () -> Unit = {},
    val onTogglePair: () -> Unit = {},
    /** 打开 WP7 调整 Subwindow（控制器 panelOpen；WP6 仅接线与返回关闭）。 */
    val onAdjust: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * W2 放映窗生产宿主（WP6）：收集控制器 [OpenState] 与 [RenderedPair] 帧流，
 * 把 SBS 像素对包装成 [Bitmap] 交给 [PlayerScreenContent]；组合时向
 * [OpenApplication.closePlayerWindowHook] 注册关闭钩子（Activity 返回回调在
 * 控制器无面板可关时调用），离开组合时注销并复位键盘焦点槽。
 */
@Composable
fun PlayerWindow(controller: OpenStereoController) {
    val state by controller.state.collectAsState()
    val pair by controller.frames.collectAsState()
    val copy = controller.copy
    val navigator = LocalSpatialNavigator.current
    val context = LocalContext.current
    val application = remember(context) { context.applicationContext as? OpenApplication }
    val activity = remember(context) { context.findOpenActivity() }

    // W2 与 W1 是不同 WindowContainer 分支，CompositionLocal 不跨分支传播；
    // 这里同样把 SAF picker 接到 OpenActivity（深度图选择由 AdjustSubwindow 调用）。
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

    DisposableEffect(navigator, application, controller) {
        val hook: () -> Unit = {
            controller.setPlayerWindowVisible(false)
            closePlayerWindow(navigator)
        }
        application?.closePlayerWindowHook = hook
        onDispose {
            if (application?.closePlayerWindowHook === hook) {
                application.closePlayerWindowHook = null
            }
            PlayerKeyFocus.reset()
        }
    }

    val frameBitmap = remember(pair) { pair?.toSbsBitmap() }

    CompositionLocalProvider(
        LocalOpenPicker provides picker,
        LocalOpenHapticPort provides rememberOpenHaptics(),
    ) {
        PlayerScreenContent(
            state = state,
            copy = copy,
            frame = frameBitmap,
            actions = PlayerActions(
                onTogglePlay = controller::togglePlay,
                onSeek = controller::seek,
                onToggleMute = controller::toggleMute,
                onSwap = controller::toggleSwap,
                onTogglePair = controller::togglePairPreview,
                onAdjust = { controller.setPanelOpen(true) },
                onClose = {
                    controller.setPlayerWindowVisible(false)
                    closePlayerWindow(navigator)
                },
            ),
        )

        // WP7 调整 Subwindow：控制器 panelOpen 时挂载 PICO Subwindow（独立空间子窗）。
        if (state.panelOpen) {
            AdjustSubwindow(
                controller = controller,
                onClose = { controller.setPanelOpen(false) },
            )
        }
    }
}

/**
 * W2 纯内容树（WP6）：顶部玻璃栏（文件名 + 深度/后端/fps 角标 +
 * 交换眼序 / 左右对照 / 调整 / 关闭）→ 错误横幅 → 中央玻璃舞台
 * [StereoSurface]（SBS 分眼或平面对照；信箱区是白玻璃而非黑边）→
 * 底部 [PlaybackBar] 玻璃胶囊 + 快捷键提示。截图测试直接渲染本函数。
 *
 * @param initialDragRatio 截图确定性拖拽接缝（透传给 [PlaybackBar]）。
 */
@Composable
fun PlayerScreenContent(
    state: OpenState,
    copy: OpenCopy,
    frame: Bitmap?,
    actions: PlayerActions = PlayerActions(),
    modifier: Modifier = Modifier,
    initialDragRatio: Float? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(OpenTokens.Space12)
            .openGlassSurface(
                shape = RoundedCornerShape(OpenTokens.RadiusWindow),
                fill = OpenTokens.GlassWindow,
                opaque = state.highContrast,
                elevation = OpenTokens.ShadowFloatElevation,
            )
            .padding(horizontal = OpenTokens.WindowPadding, vertical = OpenTokens.Space16),
        verticalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
    ) {
        PlayerTopBar(state = state, copy = copy, actions = actions)

        openErrorText(state.errorKey, copy)?.let { errorText ->
            OpenErrorBanner(text = errorText)
        }

        PlayerStage(
            state = state,
            copy = copy,
            frame = frame,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        PlaybackBar(
            state = state,
            copy = copy,
            onTogglePlay = actions.onTogglePlay,
            onSeek = actions.onSeek,
            onToggleMute = actions.onToggleMute,
            initialDragRatio = initialDragRatio,
        )

        Text(
            text = copy.shortcutHints,
            fontSize = OpenTokens.MetaSize,
            fontWeight = OpenTokens.WeightMedium,
            color = OpenTokens.Ink3,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 顶部玻璃栏：标题 / 角标在左，眼序与窗口动作在右。 */
@Composable
private fun PlayerTopBar(
    state: OpenState,
    copy: OpenCopy,
    actions: PlayerActions,
) {
    val haptics = LocalOpenHapticPort.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = OpenTokens.IconButtonVisual),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.title.ifBlank { copy.playerTitle },
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightBold,
                color = OpenTokens.Ink1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.padding(top = OpenTokens.Space8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space8),
            ) {
                OpenBadge(text = if (state.converting) depthModeLabel(state.depthMode, copy) else state.sourceLayout.label(copy), icon = OpenIcons.DepthLayers)
                state.modelBackend?.takeIf { state.converting && it.isNotBlank() }?.let { backend ->
                    OpenBadge(text = copy.backendLabel(backend))
                }
                if (state.fps > 0.5f) {
                    OpenBadge(
                        text = copy.fpsLabel(state.fps.toInt()),
                        tint = OpenTokens.Success,
                        background = OpenTokens.Success.copy(alpha = 0.14f),
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OpenIconButton(
                icon = OpenIcons.Swap,
                contentDescription = copy.swapDesc(if (state.swapped) copy.onState else copy.offState),
                onClick = {
                    haptics.confirmSelection()
                    actions.onSwap()
                },
                selected = state.swapped,
            )
            OpenIconButton(
                icon = OpenIcons.EyePair,
                contentDescription = copy.pairDesc(if (state.previewPair) copy.onState else copy.offState),
                onClick = {
                    haptics.confirmSelection()
                    actions.onTogglePair()
                },
                selected = state.previewPair,
            )
            OpenGhostButton(
                text = copy.adjust,
                onClick = {
                    haptics.commitPinch()
                    actions.onAdjust()
                },
                leadingIcon = OpenIcons.Adjust,
                contentDescription = copy.settingsDesc,
            )
            OpenIconButton(
                icon = OpenIcons.Close,
                contentDescription = copy.closePlayerWindow,
                onClick = {
                    haptics.commitPinch()
                    actions.onClose()
                },
            )
        }
    }
}

/** 中央舞台：玻璃卡承载 [StereoSurface]；加载 / 准备模型时覆盖确定性进度环与文案。 */
@Composable
private fun PlayerStage(
    state: OpenState,
    copy: OpenCopy,
    frame: Bitmap?,
    modifier: Modifier = Modifier,
) {
    OpenGlassCard(
        modifier = modifier,
        fill = OpenTokens.GlassCard,
        shape = RoundedCornerShape(OpenTokens.RadiusPanel),
        contentPadding = 0.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            StereoSurface(
                frame = frame,
                modifier = Modifier.fillMaxSize(),
                previewPair = state.previewPair,
                eyeAspectScale = state.sourceLayout.eyeAspectScale,
            )

            val showLoading = state.loading || frame == null || (state.preparingModel && !state.isVideo)
            // 加载 / 模型准备层淡入时长跟随「减少动效」设置（开启时 0ms 即时呈现）。
            androidx.compose.animation.AnimatedVisibility(
                visible = showLoading,
                enter = androidx.compose.animation.fadeIn(
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = io.github.boulea7.openstereo.ui.OpenMotion
                            .fadeDurationMs(state.reduceMotion),
                    ),
                ),
                exit = androidx.compose.animation.fadeOut(
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = io.github.boulea7.openstereo.ui.OpenMotion
                            .fadeDurationMs(state.reduceMotion),
                    ),
                ),
            ) {
                val label = if (state.preparingModel) copy.preparingModel else copy.openingMedia
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(OpenTokens.GlassCard),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    OpenProgressRing(size = 44.dp)
                    Text(
                        text = label,
                        fontSize = OpenTokens.BodySize,
                        fontWeight = OpenTokens.WeightMedium,
                        color = OpenTokens.Ink2,
                        modifier = Modifier.padding(top = OpenTokens.Space16),
                    )
                }
            }
        }
    }
}

/** 深度档位 → 双语文案。 */
private fun depthModeLabel(mode: DepthMode, copy: OpenCopy): String = when (mode) {
    DepthMode.QUICK -> copy.depthQuick
    DepthMode.MODEL -> copy.depthModel
    DepthMode.MAP -> copy.depthMap
}
