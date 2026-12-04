package io.github.boulea7.openstereo.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.app.SampleKind
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.spatial.LocalOpenHapticPort
import io.github.boulea7.openstereo.ui.LocalOpenPicker
import io.github.boulea7.openstereo.ui.components.OpenErrorBanner
import io.github.boulea7.openstereo.ui.openErrorText
import io.github.boulea7.openstereo.ui.components.OpenIconButton
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenPrimaryButton
import io.github.boulea7.openstereo.ui.components.OpenSectionTitle

/** W1 库窗的全部动作（生产由 [OpenLibraryWindow] 接控制器 / 导航；截图传假）。 */
data class OpenLibraryActions(
    /** 点击内置样片：控制器打开样片并请求打开 W2 放映窗。 */
    val onOpenSample: (SampleKind) -> Unit = {},
    /** 恢复卡「重新打开」。 */
    val onResume: () -> Unit = {},
    /** 恢复卡「知道了」（仅隐藏本会话卡片）。 */
    val onDismissResume: () -> Unit = {},
    /** 引导「不再提示 / 关闭」（持久化 guideDismissed）。 */
    val onDismissGuide: () -> Unit = {},
    /** 打开设置 Subwindow。 */
    val onOpenSettings: () -> Unit = {},
)

/**
 * W1 媒体库 / 首页窗口纯内容树（WP5）。
 *
 * 结构：品牌栏（矢量 mark + 应用名 + 标语 + 设置钮）→ 错误横幅 →
 * 恢复卡（有记录才渲染）→ 首启引导（非遮罩内联卡）→ 全宽打开文件主 CTA +
 * 提示 → 三样张片卡（[BoxWithConstraints] 宽 ≥900dp 两列、窄屏单列滚动）→
 * 空态（本会话无媒体时）。所有用户可见文案来自 [copy] 双语表；打开文件经
 * [LocalOpenPicker]（生产接 [io.github.boulea7.openstereo.platform.OpenActivity.pickMedia]，
 * 测试注入假 picker）。
 */
@Composable
fun LibraryScreen(
    state: OpenState,
    copy: OpenCopy,
    actions: OpenLibraryActions,
    modifier: Modifier = Modifier,
) {
    val picker = LocalOpenPicker.current
    val haptics = LocalOpenHapticPort.current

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
            .padding(OpenTokens.WindowPadding),
    ) {
        LibraryBrandBar(copy = copy, onOpenSettings = actions.onOpenSettings)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = OpenTokens.Space16)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(OpenTokens.GapMin),
        ) {
            openErrorText(state.errorKey, copy)?.let { errorText ->
                OpenErrorBanner(text = errorText)
            }

            state.resume?.let { entry ->
                ResumeCard(
                    entry = entry,
                    copy = copy,
                    onResume = {
                        haptics.commitPinch()
                        actions.onResume()
                    },
                    onDismiss = actions.onDismissResume,
                )
            }

            if (!state.guideDismissed) {
                OpenGuide(copy = copy, onDismiss = actions.onDismissGuide)
            }

            OpenPrimaryButton(
                text = copy.openFile,
                onClick = {
                    haptics.commitPinch()
                    picker.pickMedia()
                },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = OpenIcons.OpenFile,
                contentDescription = copy.openFile,
            )
            Text(
                text = copy.openFileHint,
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightRegular,
                color = OpenTokens.Ink3,
            )

            OpenSectionTitle(text = copy.samplesTitle)
            SamplesGrid(
                copy = copy,
                onOpenSample = { kind ->
                    haptics.commitPinch()
                    actions.onOpenSample(kind)
                },
            )

            if (state.uri == null) {
                EmptyState(
                    copy = copy,
                    onOpenFile = {
                        haptics.commitPinch()
                        picker.pickMedia()
                    },
                )
            }

            Spacer(Modifier.height(OpenTokens.Space8))
        }
    }
}

/** 品牌栏：自绘矢量 mark + appName / app_tagline + 设置按钮（开 SettingsSubwindow）。 */
@Composable
private fun LibraryBrandBar(
    copy: OpenCopy,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
    ) {
        Icon(
            imageVector = OpenIcons.BrandMark,
            contentDescription = null,
            tint = OpenTokens.CyanStrong,
            modifier = Modifier.size(44.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = copy.appName,
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightBold,
                color = OpenTokens.Ink1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = copy.appTagline,
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightMedium,
                color = OpenTokens.Ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OpenIconButton(
            icon = OpenIcons.Settings,
            contentDescription = copy.settingsDesc,
            onClick = onOpenSettings,
            iconSize = 26,
        )
    }
}

private data class SampleEntry(
    val kind: SampleKind,
    val name: String,
    val meta: String,
    val icon: ImageVector,
    val accent: Color,
    val soft: Color,
)

/** 三张三样片卡：宽 ≥900dp 两列网格（第三张占左列），窄屏单列滚动。 */
@Composable
private fun SamplesGrid(
    copy: OpenCopy,
    onOpenSample: (SampleKind) -> Unit,
) {
    val samples = remember(copy) {
        listOf(
            SampleEntry(
                kind = SampleKind.PHOTO,
                name = copy.samplePhotoName,
                meta = copy.samplePhotoMeta,
                icon = OpenIcons.Photo,
                accent = OpenTokens.CyanStrong,
                soft = OpenTokens.Cyan.copy(alpha = 0.16f),
            ),
            SampleEntry(
                kind = SampleKind.MOTION,
                name = copy.sampleMotionName,
                meta = copy.sampleMotionMeta,
                icon = OpenIcons.Film,
                accent = OpenTokens.AmberStrong,
                soft = OpenTokens.Amber.copy(alpha = 0.22f),
            ),
            SampleEntry(
                kind = SampleKind.SYNC,
                name = copy.sampleSyncName,
                meta = copy.sampleSyncMeta,
                icon = OpenIcons.Film,
                accent = OpenTokens.AmberStrong,
                soft = OpenTokens.Amber.copy(alpha = 0.22f),
            ),
        )
    }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val twoColumns = maxWidth >= 900.dp
        if (twoColumns) {
            Column(verticalArrangement = Arrangement.spacedBy(OpenTokens.GapMin)) {
                samples.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(OpenTokens.GapMin),
                    ) {
                        rowItems.forEach { entry ->
                            SampleCard(
                                entry = entry,
                                cardDescription = copy.sampleCardDesc(entry.name, entry.meta),
                                onClick = { onOpenSample(entry.kind) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(OpenTokens.GapMin)) {
                samples.forEach { entry ->
                    SampleCard(
                        entry = entry,
                        cardDescription = copy.sampleCardDesc(entry.name, entry.meta),
                        onClick = { onOpenSample(entry.kind) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 样片卡：整卡可点（Role.Button + 名称/meta 语义），60dp+ 热区由卡内边距与高度保证。 */
@Composable
private fun SampleCard(
    entry: SampleEntry,
    cardDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .openGlassSurface(
                shape = RoundedCornerShape(OpenTokens.RadiusRow),
                fill = OpenTokens.GlassCard,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = cardDescription }
            .padding(OpenTokens.Space16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(OpenTokens.RadiusControl))
                .background(entry.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = entry.accent,
                modifier = Modifier.size(28.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.meta,
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightRegular,
                color = OpenTokens.Ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
