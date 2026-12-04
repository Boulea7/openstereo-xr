package io.github.boulea7.openstereo.tokens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * OpenStereo 冷白液态玻璃 v1 设计令牌。
 *
 * 视觉契约（任务书 WP1 / 评分视觉项）：纯白液态玻璃、无黑边、有真实打光；
 * 冷调纸面 + 冷墨文字，主强调为冷青 [Cyan]，深度近景强调为暖琥珀 [Amber]。
 * 玻璃面四层材质：主窗 [GlassWindow]（86% 冷白）、强面 [GlassElevated]（94%）、
 * 内卡 [GlassCard]（72%）、胶囊铬件 [GlassPill]（62%）；反光边是 1.5dp
 * 冷调渐变光边（[EdgeLight]），全工程禁止黑色/深灰实色描边。
 *
 * 颜色 hex 为 ARGB（`Color(0xAARRGGBB)`），与任务书给定值 1:1 对应。
 */
object OpenTokens {

    // ==================================================================
    // 1. 间距（4dp 基准；Space<N> 的 N 即 dp 值，覆盖 4..64）
    // ==================================================================
    val Space4: Dp = 4.dp
    val Space8: Dp = 8.dp
    val Space12: Dp = 12.dp
    val Space16: Dp = 16.dp
    val Space20: Dp = 20.dp
    val Space24: Dp = 24.dp
    val Space32: Dp = 32.dp
    val Space40: Dp = 40.dp
    val Space48: Dp = 48.dp
    val Space64: Dp = 64.dp

    val GapMin: Dp = 16.dp          // 相邻控件最小间距（SP-ERG-002）
    val CardPadding: Dp = 20.dp     // 卡片内边距
    val WindowPadding: Dp = 24.dp   // 窗口内边距

    // ---- 热区 / 产品尺寸契约（所有 gaze/pinch 动作保留手柄与键盘兜底）----
    val HitMin: Dp = 60.dp           // 眼动 + 捏合最小目标（SP-ERG-001）
    val IconButtonVisual: Dp = 64.dp // 图标按钮视觉尺寸
    val SliderHitHeight: Dp = 62.dp  // 进度/强度滑块触摸热区高度

    // ==================================================================
    // 2. 同心圆角与反光边
    // ==================================================================
    val RadiusWindow: Dp = 32.dp    // 主窗口 / 大面板
    val RadiusPanel: Dp = 24.dp     // 面板 / 卡片容器
    val RadiusRow: Dp = 18.dp       // 行 / 列表项
    val RadiusControl: Dp = 16.dp   // 按钮 / 输入控件
    val RadiusPill: Dp = 999.dp     // 胶囊 / 芯片
    val RimWidth: Dp = 1.5.dp       // 渐变反光边宽度

    // ==================================================================
    // 3. 冷白纸面色板
    // ==================================================================
    val Paper0: Color = Color(0xFFF2F7FA)  // 页面兜底冷灰蓝白
    val Paper1: Color = Color(0xFFFAFCFE)  // 最浅冷白
    val Paper2: Color = Color(0xFFFFFFFF)  // 最高亮纸面

    // 冷墨文字（正文在冷白玻璃上对比 ≥ 4.5:1）
    val Ink1: Color = Color(0xFF10202E)    // 主文字 / 主按钮深面
    val Ink2: Color = Color(0xFF33455A)    // 次文字
    val Ink3: Color = Color(0xFF51657A)    // 弱文字 / 说明

    // 品牌强调：冷青（双眼 / 深度 / 主 CTA 点缀）
    val Cyan: Color = Color(0xFF4CC9F0)
    val CyanStrong: Color = Color(0xFF0E7FA8)
    /** 主按钮深面：品牌深青蓝（奶白字对比 ≥ 4.5:1），不再用近黑填充。 */
    val PrimaryFill: Color = CyanStrong

    // 深度近景强调：暖琥珀（深度档位 / 「近」指示）
    val Amber: Color = Color(0xFFFFB454)
    val AmberStrong: Color = Color(0xFF8A5A12)

    // 语义色
    val Success: Color = Color(0xFF2F7D5F)
    val Danger: Color = Color(0xFFC04B3E)

    // 玻璃内分隔线：冷墨低透明发丝线（绝不用黑色描边）
    val Hairline: Color = Color(0x2410202E)
    /** 实底高对比降级时的 1dp 发丝边。 */
    val RimHairline: Color = Hairline

    // ==================================================================
    // 4. 玻璃面四层材质（ARGB 与任务书值一致）
    // ==================================================================
    val GlassWindow: Color = Color(0xDBF7FBFE)   // 主窗 86% 冷白
    val GlassElevated: Color = Color(0xF0FFFFFF) // 强阅读面 94%
    val GlassCard: Color = Color(0xB8FFFFFF)     // 内卡 72%
    val GlassPill: Color = Color(0x9EFFFFFF)    // 胶囊铬件 62%

    // ==================================================================
    // 5. 光学打光与反光边（冷调渐变；是光，不是边框）
    // ==================================================================
    /** 表面打光：左上冷柔光箱 + 右下冷青环境反弹。 */
    val FaceLight: Brush = Brush.linearGradient(
        0.00f to Color.White.copy(alpha = 0.92f),
        0.42f to Color.White.copy(alpha = 0.10f),
        0.56f to Color.Transparent,
        1.00f to Color(0x33DCEEFF),
    )

    /** 1.5dp 冷调渐变反光边停止序列（左上硬高光 → 中段近透明 → 右下收光）。 */
    val EdgeLight: Brush = Brush.linearGradient(
        0.00f to Color(0xFAFFFFFF),
        0.14f to Color(0xB8FFFFFF),
        0.38f to Color(0x2EFFFFFF),
        0.52f to Color(0x0DFFFFFF),
        0.74f to Color(0x4DFFFFFF),
        1.00f to Color(0xD1EAF6FF),
    )

    // ==================================================================
    // 6. 阴影（冷墨 tint 的 Compose elevation 映射）
    // ==================================================================
    val ShadowTint: Color = Color(0x4D1B2A3A)
    val ShadowPanelElevation: Dp = 8.dp
    val ShadowFloatElevation: Dp = 10.dp
    val ShadowChromeElevation: Dp = 6.dp
    val ShadowControlElevation: Dp = 4.dp

    // ==================================================================
    // 7. 字阶（空间 Micro-OLED 友好：正文 ≥17sp，辅助 15sp）
    // ==================================================================
    val DisplaySize = 34.sp   // 窗口大标题
    val TitleSize = 22.sp     // 面板标题
    val BodySize = 17.sp      // 正文
    val MetaSize = 15.sp      // 辅助 / 字幕行

    val WeightRegular: FontWeight = FontWeight.Normal
    val WeightMedium: FontWeight = FontWeight.Medium
    val WeightSemibold: FontWeight = FontWeight.SemiBold
    val WeightBold: FontWeight = FontWeight.Bold

    // ==================================================================
    // 8. 动效：统一 NoBouncy / MediumLow；淡入 150ms
    // ==================================================================
    fun <T> contentSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    const val FADE_DURATION_MS = 150
}

/** 强制 60×60dp 眼手捏合 / 手柄射线 / 键盘焦点等价热区（SP-ERG-001）。 */
fun Modifier.openHitTarget(): Modifier =
    this.sizeIn(minWidth = OpenTokens.HitMin, minHeight = OpenTokens.HitMin)

/**
 * OpenStereo 统一冷白液态玻璃承载面：
 * 冷调投影 → clip → 半透冷白填充 → [OpenTokens.FaceLight] 打光 →
 * 1.5dp [OpenTokens.EdgeLight] 渐变反光边。
 *
 * @param shape 同心圆角形状，默认面板半径 [OpenTokens.RadiusPanel]
 * @param fill 玻璃填充色（[OpenTokens.GlassWindow]/[GlassElevated]/[GlassCard]/[GlassPill]）
 * @param opaque 实底高对比降级：填充取不透明实色 + 1dp [OpenTokens.RimHairline] 发丝边
 * @param rim 反光边画笔
 * @param faceLight 表面打光画笔
 * @param elevation 阴影 elevation
 */
fun Modifier.openGlassSurface(
    shape: Shape = RoundedCornerShape(OpenTokens.RadiusPanel),
    fill: Color = OpenTokens.GlassCard,
    opaque: Boolean = false,
    rim: Brush = OpenTokens.EdgeLight,
    faceLight: Brush = OpenTokens.FaceLight,
    elevation: Dp = OpenTokens.ShadowPanelElevation,
): Modifier {
    if (opaque) {
        return this
            .clip(shape)
            .background(fill.copy(alpha = 1f))
            .border(width = 1.dp, color = OpenTokens.RimHairline, shape = shape)
    }
    return this
        .shadow(elevation, shape, clip = false, ambientColor = OpenTokens.ShadowTint, spotColor = OpenTokens.ShadowTint)
        .clip(shape)
        .background(fill)
        .background(faceLight)
        .border(width = OpenTokens.RimWidth, brush = rim, shape = shape)
}
