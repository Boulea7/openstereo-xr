package io.github.boulea7.openstereo.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.core.KeyCodes
import io.github.boulea7.openstereo.core.PlaybackPolicy
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.spatial.LocalOpenHapticPort
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.ui.components.OpenGlassCard
import io.github.boulea7.openstereo.ui.components.OpenIconButton
import io.github.boulea7.openstereo.ui.components.OpenIconButtonVariant
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenSliderThumb

/**
 * W2 底部玻璃播放胶囊（WP6 / C7 修正）：
 * 主播放钮 64dp 深面奶白图标 + `playPauseDesc`；双时间 [formatClock]；
 * 进度条为自定义 scrubber——拖拽只更新本地 [PlaybackBarState] 与时间气泡，
 * **不 seek**，松手时 [PlaybackBarState.finishDrag] 换算目标并由本组件
 * 恰好调用一次 [onSeek]；手势取消不提交。拇指固定 24dp 不放大、不越轨；
 * 滑块语义 `contentDescription = positionDesc`、热区高 ≥62dp；聚焦后
 * ←/→ 按 5s（Shift 15s）键盘 seek。静音钮仅在 [OpenState.hasAudioTrack]
 * 时显示，描述随开关态切换。
 *
 * @param initialDragRatio 截图确定性接缝：非 null 时首帧即渲染拖拽气泡 / 拇指位置。
 */
@Composable
fun PlaybackBar(
    state: OpenState,
    copy: OpenCopy,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
    initialDragRatio: Float? = null,
) {
    // 不绑定 commitSeek sink：提交由 onDragEnd 统一调用一次 onSeek，
    // 状态机自身的 sink 计数由 PlayerControlsStateTest 单独锁定。
    val barState = remember { PlaybackBarState() }
    var dragRatio by remember(initialDragRatio) { mutableStateOf(initialDragRatio) }
    val haptics = LocalOpenHapticPort.current

    val displayRatio = dragRatio
        ?: PlaybackBarState.positionToRatio(state.positionMs, state.durationMs)
    val previewPosition = dragRatio?.let {
        PlaybackBarState.ratioToPositionMs(it, state.durationMs)
    } ?: state.positionMs

    OpenGlassCard(
        modifier = modifier.fillMaxWidth(),
        fill = OpenTokens.GlassElevated,
        contentPadding = OpenTokens.Space16,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OpenTokens.GapMin),
        ) {
            Text(
                text = formatClock(previewPosition),
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink2,
                textAlign = TextAlign.Start,
                modifier = Modifier.width(72.dp),
            )

            OpenIconButton(
                icon = if (state.playing) OpenIcons.Pause else OpenIcons.Play,
                contentDescription = copy.playPauseDesc,
                onClick = {
                    haptics.confirmSelection()
                    onTogglePlay()
                },
                variant = OpenIconButtonVariant.PRIMARY,
                iconSize = 28,
                modifier = Modifier.onFocusChanged {
                    PlayerKeyFocus.playFocused = it.isFocused
                },
            )

            ProgressScrubber(
                ratio = displayRatio,
                dragRatio = dragRatio,
                durationMs = state.durationMs,
                contentDescription = copy.positionDesc,
                modifier = Modifier.weight(1f),
                onDragStart = { ratio ->
                    barState.beginDrag(ratio)
                    dragRatio = ratio
                },
                onDragChange = { ratio ->
                    barState.updateDrag(ratio)
                    dragRatio = ratio
                },
                onDragEnd = {
                    val target = barState.finishDrag(state.durationMs)
                    dragRatio = null
                    if (target != null) {
                        haptics.commitPinch()
                        onSeek(target)
                    }
                },
                onDragCancel = {
                    barState.cancelDrag()
                    dragRatio = null
                },
                onKeySeek = { deltaMs ->
                    onSeek(PlaybackPolicy.clampSeek(state.positionMs + deltaMs, state.durationMs))
                },
                onFocusChanged = { focused -> PlayerKeyFocus.sliderFocused = focused },
            )

            Text(
                text = formatClock(state.durationMs),
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightMedium,
                color = OpenTokens.Ink3,
                textAlign = TextAlign.End,
                modifier = Modifier.width(72.dp),
            )

            if (state.hasAudioTrack) {
                OpenIconButton(
                    icon = if (state.muted) OpenIcons.Mute else OpenIcons.VolumeOn,
                    contentDescription = copy.muteDesc(if (state.muted) copy.onState else copy.offState),
                    onClick = onToggleMute,
                    iconSize = 26,
                    selected = state.muted,
                )
            }
        }
    }
}

/**
 * 进度 scrubber：62dp 语义 / 热区高度，上方拖拽时间气泡 + 下方轨道与固定拇指。
 * 手势只更新本地比例；提交由 [PlaybackBar] 在结束回调里经状态机完成。
 */
@Composable
private fun ProgressScrubber(
    ratio: Float,
    dragRatio: Float?,
    durationMs: Long,
    contentDescription: String,
    modifier: Modifier = Modifier,
    onDragStart: (Float) -> Unit,
    onDragChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onKeySeek: (Long) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    Column(
        modifier = modifier
            .heightIn(min = OpenTokens.SliderHitHeight)
            .focusable()
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .onKeyEvent { event ->
                // PICO 分支 Compose KeyEvent 是包装 android.view.KeyEvent 的
                // value class；直接取 native 事件判定动作 / 键码 / Shift。
                val native = event.nativeKeyEvent
                if (native.action != android.view.KeyEvent.ACTION_DOWN) return@onKeyEvent false
                val step = if (native.isShiftPressed) {
                    PlaybackPolicy.SEEK_SHIFT_STEP_MS
                } else {
                    PlaybackPolicy.SEEK_STEP_MS
                }
                when (native.keyCode) {
                    KeyCodes.KEYCODE_DPAD_LEFT -> {
                        onKeySeek(-step)
                        true
                    }
                    KeyCodes.KEYCODE_DPAD_RIGHT -> {
                        onKeySeek(step)
                        true
                    }
                    else -> false
                }
            }
            .semantics {
                this.contentDescription = contentDescription
                // PICO Compose 分支的 Role 枚举没有 Slider 常量；进度语义由
                // contentDescription + 方向键处理与 Activity 路由共同保证。
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val r = (offset.x / size.width).coerceIn(0f, 1f)
                        onDragStart(r)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragCancel,
                    onHorizontalDrag = { change, _ ->
                        val r = (change.position.x / size.width).coerceIn(0f, 1f)
                        onDragChange(r)
                    },
                )
            },
    ) {
        // 时间气泡车道（拖拽时显示；固定 30dp 车道保证轨道不跳动）。
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
        ) {
            if (dragRatio != null) {
                val bubbleWidth = 76.dp
                val bubbleStart = (maxWidth * dragRatio - bubbleWidth / 2)
                    .coerceIn(0.dp, maxWidth - bubbleWidth)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = bubbleStart)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OpenTokens.Ink1)
                        .padding(horizontal = OpenTokens.Space12, vertical = 4.dp),
                ) {
                    Text(
                        text = formatClock(PlaybackBarState.ratioToPositionMs(dragRatio, durationMs)),
                        fontSize = OpenTokens.MetaSize,
                        fontWeight = OpenTokens.WeightBold,
                        color = OpenTokens.Paper2,
                    )
                }
            }
        }

        // 轨道 + 固定拇指车道。
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val trackHeight = 8.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(OpenTokens.RadiusPill))
                    .background(OpenTokens.Hairline),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(OpenTokens.RadiusPill))
                        .background(OpenTokens.Cyan),
                )
            }
            val thumbSize = 24.dp
            val thumbStart = (maxWidth * ratio - thumbSize / 2)
                .coerceIn(0.dp, maxWidth - thumbSize)
            OpenSliderThumb(
                modifier = Modifier.padding(start = thumbStart),
                size = thumbSize,
            )
        }
    }
}
