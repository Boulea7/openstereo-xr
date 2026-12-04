package io.github.boulea7.openstereo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.SliderDefaults
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.SwitchDefaults
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.tokens.openHitTarget

/**
 * OpenStereo 白玻璃组件库（WP5）。
 *
 * 所有交互控件满足眼动 + 捏合 + 手柄射线 + 键盘焦点的等价可达性：
 * 视觉尺寸与热区遵循 [OpenTokens.HitMin]（60dp）/ [OpenTokens.IconButtonVisual]
 * （64dp）/ [OpenTokens.SliderHitHeight]（62dp）契约；图标按钮必带
 * `contentDescription`，自定义可点容器挂 `Role.Button` + semantics。
 * 视觉统一为纯白液态玻璃 + 深青蓝 [OpenTokens.PrimaryFill] 主按钮（奶白字），
 * 全工程不使用黑色实边 / emoji / 第三方图标。
 */

/** 图标按钮色调：玻璃铬件 / Ink1 深面（主播放等）。 */
enum class OpenIconButtonVariant { GLASS, PRIMARY }

/** 玻璃承载卡片：四层材质之一的内卡 + 统一内边距。 */
@Composable
fun OpenGlassCard(
    modifier: Modifier = Modifier,
    fill: Color = OpenTokens.GlassCard,
    opaque: Boolean = false,
    shape: Shape = RoundedCornerShape(OpenTokens.RadiusPanel),
    contentPadding: Dp = OpenTokens.CardPadding,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .openGlassSurface(shape = shape, fill = fill, opaque = opaque)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * 主按钮：[OpenTokens.Ink1] 深面 + 奶白 [OpenTokens.Paper2] 字，
 * 最小高度 64dp 并叠加 [openHitTarget]（≥60dp 热区）；[contentDescription]
 * 非空时合并到文案语义（纯图标场景也可直接用 [OpenIconButton]）。
 */
@Composable
fun OpenPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    contentDescription: String? = null,
) {
    val shape = RoundedCornerShape(OpenTokens.RadiusControl)
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 64.dp)
            .openHitTarget(),
        colors = ButtonDefaults.buttonColors(
            containerColor = OpenTokens.PrimaryFill,
            contentColor = OpenTokens.Paper2,
        ),
        shape = shape,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space8),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = OpenTokens.Paper2,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = text,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Paper2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
        }
    }
}

/** 次级幽灵按钮：半透玻璃胶囊 + 冷墨发丝边 + 冷墨字，热区 ≥60dp。 */
@Composable
fun OpenGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    contentDescription: String? = null,
    danger: Boolean = false,
    /** 文案最大行数；长标题（如许可文档名）传 2 允许折行，默认单行省略。 */
    maxLines: Int = 1,
) {
    val shape = RoundedCornerShape(OpenTokens.RadiusControl)
    val ink = if (danger) OpenTokens.Danger else OpenTokens.Ink1
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .openHitTarget()
            .border(width = 1.dp, color = OpenTokens.RimHairline, shape = shape),
        colors = ButtonDefaults.buttonColors(
            containerColor = OpenTokens.GlassPill,
            contentColor = ink,
        ),
        shape = shape,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space8),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = text,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightMedium,
                color = ink,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
        }
    }
}

/**
 * 图标按钮：64dp 视觉铬件（[OpenTokens.IconButtonVisual]）+ [openHitTarget]
 * 保证 ≥60dp 热区；[contentDescription] 必填。禁用时移出焦点环并置弱色。
 */
@Composable
fun OpenIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = OpenTokens.Ink1,
    iconSize: Int = 26,
    selected: Boolean = false,
    variant: OpenIconButtonVariant = OpenIconButtonVariant.GLASS,
) {
    val container = when {
        !enabled -> OpenTokens.GlassPill
        selected -> OpenTokens.Cyan.copy(alpha = 0.20f)
        variant == OpenIconButtonVariant.PRIMARY -> OpenTokens.PrimaryFill
        else -> OpenTokens.GlassPill
    }
    val iconTint = when {
        !enabled -> OpenTokens.Ink3
        selected -> OpenTokens.CyanStrong
        variant == OpenIconButtonVariant.PRIMARY -> OpenTokens.Paper2
        else -> tint
    }
    IconButton(
        onClick = { if (enabled) onClick() },
        enabled = true,
        modifier = modifier
            .size(OpenTokens.IconButtonVisual)
            .openHitTarget()
            .then(
                if (enabled) {
                    Modifier
                } else {
                    Modifier
                        .semantics { disabled() }
                        .focusProperties { canFocus = false }
                },
            ),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = iconTint),
        shape = RoundedCornerShape(OpenTokens.RadiusControl),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize.dp),
        )
    }
}

/** 分段控件的一项。 */
data class OpenSegmentOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
    val contentDescription: String? = null,
    /** false 时该段禁用（移出焦点环、置弱色、不响应选择），如模型资产缺失。 */
    val enabled: Boolean = true,
)

/**
 * 品牌分段控件：每段最小高度 60dp（[OpenTokens.HitMin]），自定义可点容器带
 * Role.Button + selected 语义；选中段为 Ink1 深面奶白字。
 */
@Composable
fun <T> OpenSegmented(
    options: List<OpenSegmentOption<T>>,
    selected: T? = null,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    groupContentDescription: String? = null,
    equalWidth: Boolean = true,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(OpenTokens.RadiusPill))
            .background(OpenTokens.GlassPill)
            .border(1.dp, OpenTokens.Hairline, RoundedCornerShape(OpenTokens.RadiusPill))
            .padding(OpenTokens.Space4)
            .then(
                if (groupContentDescription != null) {
                    Modifier.semantics { this.contentDescription = groupContentDescription }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space4),
    ) {
        options.forEach { option ->
            val isSelected = option.value == selected
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .then(if (equalWidth) Modifier.weight(1f) else Modifier.sizeIn(minWidth = 96.dp))
                    .heightIn(min = OpenTokens.HitMin)
                    .clip(RoundedCornerShape(OpenTokens.RadiusPill))
                    .background(if (isSelected && option.enabled) OpenTokens.PrimaryFill else Color.Transparent)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = option.enabled,
                        role = Role.Button,
                        onClick = { onSelect(option.value) },
                    )
                    .then(
                        if (option.enabled) {
                            Modifier
                        } else {
                            Modifier
                                .semantics { disabled() }
                                .focusProperties { canFocus = false }
                        },
                    )
                    .semantics {
                        this.selected = isSelected
                        contentDescription = option.contentDescription ?: option.label
                    }
                    .padding(horizontal = OpenTokens.Space12, vertical = OpenTokens.Space8),
                contentAlignment = Alignment.Center,
            ) {
                val contentColor = when {
                    !option.enabled -> OpenTokens.Ink3
                    isSelected -> OpenTokens.Paper2
                    else -> OpenTokens.Ink1
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space8),
                ) {
                    if (option.icon != null) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = if (isSelected && option.enabled) OpenTokens.Paper2 else OpenTokens.Ink2,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = option.label,
                        fontSize = OpenTokens.BodySize,
                        fontWeight = OpenTokens.WeightSemibold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 设置行：左标签 + 右品牌 Switch；行高 ≥62dp，Switch 带标签语义与 60dp 热区。
 * [semanticsDescription] 可传入完整语义描述（如「交换左右眼画面，当前：开」），
 * 缺省时语义回退为 [label]。
 */
@Composable
fun OpenSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    semanticsDescription: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = OpenTokens.SliderHitHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontSize = OpenTokens.BodySize,
            fontWeight = OpenTokens.WeightRegular,
            color = if (enabled) OpenTokens.Ink1 else OpenTokens.Ink3,
            modifier = Modifier.weight(1f).padding(end = OpenTokens.GapMin),
        )
        Switch(
            checked = checked,
            onCheckedChange = { if (enabled) onCheckedChange(it) },
            enabled = enabled,
            modifier = Modifier
                .openHitTarget()
                .semantics { contentDescription = semanticsDescription ?: label },
            colors = SwitchDefaults.switchColors(
                checkedTrackColor = OpenTokens.CyanStrong,
                checkedThumbColor = OpenTokens.Paper2,
                uncheckedTrackColor = OpenTokens.Hairline,
                uncheckedThumbColor = OpenTokens.Paper2,
            ),
        )
    }
}

/**
 * 滑块行：标签 + 当前值 + PICO [Slider]。滑块触摸热区高度 ≥62dp
 * （[OpenTokens.SliderHitHeight]），拇指使用固定奶白配色不放大；
 * 聚焦变化经 [onFocusChanged] 供根键盘路由登记。
 *
 * 键盘等价路径（SPEC §6.5）：滑块聚焦时 ←/→ 由 [onKeyAdjust] 处理，
 * 普通步长 1%、Shift 步长 5%（delta 为归一化比例）；拖拽松手经
 * [onValueChangeFinished] 提交持久化。PICO Slider 自身不处理方向键，
 * 故这里显式挂 [androidx.compose.ui.input.key.onKeyEvent]。
 */
@Composable
fun OpenSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    valueText: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    onKeyAdjust: ((deltaRatio: Float, shift: Boolean) -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OpenTokens.Space8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightMedium,
                color = if (enabled) OpenTokens.Ink1 else OpenTokens.Ink3,
                modifier = Modifier.weight(1f).padding(end = OpenTokens.Space16),
            )
            Text(
                text = valueText,
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.CyanStrong,
                textAlign = TextAlign.End,
            )
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = { if (enabled) onValueChange(it) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = OpenTokens.SliderHitHeight)
                .focusable(enabled = enabled)
                .onFocusChanged { focusState -> onFocusChanged?.invoke(focusState.isFocused) }
                .then(
                    if (onKeyAdjust != null) {
                        Modifier.onKeyEvent { event ->
                            val native = event.nativeKeyEvent
                            if (native.action != android.view.KeyEvent.ACTION_DOWN) return@onKeyEvent false
                            val keyCode = native.keyCode
                            if (keyCode != android.view.KeyEvent.KEYCODE_DPAD_LEFT &&
                                keyCode != android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                            ) {
                                return@onKeyEvent false
                            }
                            val delta = if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                                if (native.isShiftPressed) 0.05f else 0.01f
                            } else {
                                if (native.isShiftPressed) -0.05f else -0.01f
                            }
                            onKeyAdjust(delta, native.isShiftPressed)
                            true
                        }
                    } else {
                        Modifier
                    },
                )
                .semantics { contentDescription = label },
            valueRange = range,
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
            colors = SliderDefaults.sliderColors(
                trackColor = OpenTokens.Hairline,
                progressColor = OpenTokens.Cyan,
                progressHighColor = OpenTokens.CyanStrong,
                thumbColor = OpenTokens.Paper2,
                thumbHighColor = OpenTokens.Paper2,
                segmentDotColor = OpenTokens.Hairline,
            ),
        )
    }
}

/** 状态角标（文字 + 可选自绘图标，双编码不仅靠颜色）。 */
@Composable
fun OpenBadge(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = OpenTokens.CyanStrong,
    background: Color = OpenTokens.Cyan.copy(alpha = 0.16f),
    contentDescription: String? = null,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(OpenTokens.RadiusPill))
            .background(background)
            .padding(horizontal = OpenTokens.Space12, vertical = 6.dp)
            .semantics { this.contentDescription = contentDescription ?: text },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space4),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = text,
            fontSize = OpenTokens.MetaSize,
            fontWeight = OpenTokens.WeightBold,
            color = tint,
            maxLines = 1,
        )
    }
}

/**
 * 错误 / 提示横幅：冷白玻璃 + 柔朱语义 + 自绘警告图标，
 * 语义为 [LiveRegionMode.Polite]（出现时由无障碍服务礼貌播报）。
 * [onDismiss] 非空时右侧给 64dp 图标关闭钮。
 */
@Composable
fun OpenErrorBanner(
    text: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    dismissDescription: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .openGlassSurface(
                shape = RoundedCornerShape(OpenTokens.RadiusRow),
                fill = OpenTokens.Danger.copy(alpha = 0.10f),
                elevation = OpenTokens.ShadowChromeElevation,
            )
            .padding(horizontal = OpenTokens.Space16, vertical = OpenTokens.Space12)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
    ) {
        Icon(
            imageVector = OpenIcons.Alert,
            contentDescription = null,
            tint = OpenTokens.Danger,
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = text,
            fontSize = OpenTokens.BodySize,
            fontWeight = OpenTokens.WeightMedium,
            color = OpenTokens.Ink1,
            modifier = Modifier.weight(1f),
        )
        if (onDismiss != null) {
            OpenIconButton(
                icon = OpenIcons.Close,
                contentDescription = dismissDescription ?: text,
                onClick = onDismiss,
                iconSize = 20,
            )
        }
    }
}

/** 分区标题：冷墨半粗 22sp + 冷青 accent 竖条。 */
@Composable
fun OpenSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = OpenTokens.CyanStrong,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
    ) {
        Box(
            modifier = Modifier
                .size(width = 5.dp, height = 22.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(accent),
        )
        Text(
            text = text,
            fontSize = OpenTokens.TitleSize,
            fontWeight = OpenTokens.WeightSemibold,
            color = OpenTokens.Ink1,
        )
    }
}

/** 确定性玻璃进度环（加载 / 准备模型）；首帧为固定 270° 弧，动画不影响截图。 */
@Composable
fun OpenProgressRing(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color = OpenTokens.CyanStrong,
) {
    androidx.compose.foundation.Canvas(
        modifier = modifier.size(size),
    ) {
        val stroke = 5.dp.toPx()
        val inset = stroke / 2f
        val arcSize = androidx.compose.ui.geometry.Size(size.toPx() - stroke, size.toPx() - stroke)
        drawArc(
            color = tint.copy(alpha = 0.18f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = arcSize,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
        drawArc(
            color = tint,
            startAngle = -90f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = arcSize,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
    }
}

/** 圆形奶白拇指（进度滑块固定尺寸，不随拖拽放大）。 */
@Composable
fun OpenSliderThumb(modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(OpenTokens.Paper2)
            .border(1.5.dp, OpenTokens.CyanStrong, CircleShape),
    )
}
