package io.github.boulea7.openstereo.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.windows.Subwindow
import com.pico.spatial.ui.design.windows.SubwindowPlacement
import com.pico.spatial.ui.platform.ViewPoint
import io.github.boulea7.openstereo.OpenAppInfo
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.ui.components.OpenGhostButton
import io.github.boulea7.openstereo.ui.components.OpenGlassCard
import io.github.boulea7.openstereo.ui.components.OpenIconButton
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenSwitchRow
import io.github.boulea7.openstereo.ui.legal.AndroidAssetLegalLoader
import io.github.boulea7.openstereo.ui.legal.LegalScreen

/** 设置 Subwindow 内的子面板导航（WP5：主页 / 法律 / 隐私）。 */
private enum class SettingsPanel { MAIN, LEGAL, PRIVACY }

/**
 * W1 右侧设置 Subwindow（WP5，照 photospace `SettingsSubwindow`）：
 * 用 PICO Spatial [Subwindow] + [SubwindowPlacement.Right]，跟随 Front/Left
 * 视点；纯内容 [SettingsContent] 不含 Spatial 宿主，供 Roborazzi 直接渲染。
 *
 * - 高对比 / 减少动效 [OpenSwitchRow] 绑定控制器状态并经检查点持久化；
 * - 语言行只读跟随系统（v0.2 才做应用内切换）；
 * - 关于 / 第三方许可开 [LegalScreen]（读 assets/model-licenses，WP10 补齐）；
 * - 隐私行开 [PrivacyPanel]。
 */
@Composable
fun SettingsSubwindow(
    controller: OpenStereoController,
    onClose: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val copy = controller.copy
    val context = LocalContext.current
    val legalLoader = remember(context) { AndroidAssetLegalLoader(context.applicationContext) }
    var panel by remember { mutableStateOf(SettingsPanel.MAIN) }
    val followPoints = remember { setOf(ViewPoint.Front, ViewPoint.Left) }

    // 源码入口走系统浏览器 Intent；本应用 Manifest 无 INTERNET 权限，
    // 网络访问由浏览器进程完成；无浏览器 / 宿主异常时 runCatching 不崩溃。
    val openSource: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(OpenAppInfo.SOURCE_URL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    Subwindow(
        followViewpoints = followPoints,
        placement = SubwindowPlacement.Right,
        focusable = true,
    ) {
        when (panel) {
            SettingsPanel.MAIN -> SettingsContent(
                state = state,
                copy = copy,
                onHighContrast = controller::setHighContrast,
                onReduceMotion = controller::setReduceMotion,
                onOpenLegal = { panel = SettingsPanel.LEGAL },
                onOpenPrivacy = { panel = SettingsPanel.PRIVACY },
                onOpenSource = openSource,
                onClose = onClose,
            )
            SettingsPanel.LEGAL -> LegalScreen(
                copy = copy,
                loader = legalLoader,
                onBack = { panel = SettingsPanel.MAIN },
            )
            SettingsPanel.PRIVACY -> PrivacyPanel(
                copy = copy,
                onBack = { panel = SettingsPanel.MAIN },
            )
        }
    }
}

/** 设置面板纯内容（截图测试直接渲染本 composable）。 */
@Composable
fun SettingsContent(
    state: OpenState,
    copy: OpenCopy,
    onHighContrast: (Boolean) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
    onOpenLegal: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onClose: () -> Unit,
    onOpenSource: () -> Unit = {},
    versionName: String = OpenAppInfo.VERSION_NAME,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(SETTINGS_PANEL_WIDTH_DP.dp)
            .fillMaxHeight()
            .openGlassSurface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(OpenTokens.RadiusWindow),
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
                text = copy.settings,
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
                modifier = Modifier.weight(1f),
            )
            OpenIconButton(
                icon = OpenIcons.Close,
                contentDescription = copy.closeDesc,
                onClick = onClose,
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
            SettingsGroupCard(title = copy.settingsAppearance) {
                OpenSwitchRow(
                    label = copy.highContrast,
                    checked = state.highContrast,
                    onCheckedChange = onHighContrast,
                )
                OpenSwitchRow(
                    label = copy.reduceMotion,
                    checked = state.reduceMotion,
                    onCheckedChange = onReduceMotion,
                )
            }

            OpenGlassCard(
                modifier = Modifier.fillMaxWidth(),
                fill = OpenTokens.GlassCard,
                contentPadding = OpenTokens.Space16,
            ) {
                // 语言行只读跟随系统（v0.2 才提供应用内切换）；整句即行标签与取值。
                Text(
                    text = copy.languageRow,
                    fontSize = OpenTokens.BodySize,
                    fontWeight = OpenTokens.WeightRegular,
                    color = OpenTokens.Ink2,
                )
            }

            SettingsGroupCard(title = copy.about) {
                Text(
                    text = copy.aboutVersionLine(versionName),
                    fontSize = OpenTokens.MetaSize,
                    fontWeight = OpenTokens.WeightBold,
                    color = OpenTokens.CyanStrong,
                )
                OpenGhostButton(
                    text = copy.sourceCode,
                    onClick = onOpenSource,
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = OpenIcons.DepthLayers,
                    contentDescription = copy.sourceCode,
                )
                OpenGhostButton(
                    text = copy.about,
                    onClick = onOpenLegal,
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = OpenIcons.Info,
                    contentDescription = copy.legalTitle,
                )
                OpenGhostButton(
                    text = copy.privacyRow,
                    onClick = onOpenPrivacy,
                    modifier = Modifier.fillMaxWidth(),
                    contentDescription = copy.privacyRow,
                )
                OpenGhostButton(
                    text = copy.thirdPartyRow,
                    onClick = onOpenLegal,
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = OpenIcons.DepthLayers,
                    contentDescription = copy.thirdPartyRow,
                )
            }
        }
    }
}

/** 设置分组内卡（不叠第二层渐变玻璃，用内卡 + 发丝线分层）。 */
@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    OpenGlassCard(
        modifier = Modifier.fillMaxWidth(),
        fill = OpenTokens.GlassCard,
        contentPadding = OpenTokens.Space16,
    ) {
        Text(
            text = title,
            fontSize = OpenTokens.MetaSize,
            fontWeight = OpenTokens.WeightBold,
            color = OpenTokens.CyanStrong,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = OpenTokens.Space4),
            verticalArrangement = Arrangement.spacedBy(OpenTokens.Space4),
            content = content,
        )
    }
}
