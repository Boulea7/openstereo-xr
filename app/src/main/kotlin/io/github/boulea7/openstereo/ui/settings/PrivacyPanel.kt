package io.github.boulea7.openstereo.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.ui.components.OpenGhostButton

/** 设置 Subwindow 固定宽度（dp）：右侧 380dp 面板，与 photospace 已验证口径一致。 */
const val SETTINGS_PANEL_WIDTH_DP: Int = 380

/**
 * 隐私面板（WP5）：应用内展示与仓库 [PRIVACY.md] 核心承诺同口径的双语摘要
 * （零权限 / 无网络 / 本地处理 / 私有偏好）。完整带发行主体占位的政策在 WP10
 * 随商店材料定稿；本面板不包含任何占位符。
 */
@Composable
fun PrivacyPanel(
    copy: OpenCopy,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(SETTINGS_PANEL_WIDTH_DP.dp)
            .fillMaxHeight()
            .openGlassSurface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(OpenTokens.RadiusWindow),
                fill = OpenTokens.GlassElevated,
            )
            .padding(OpenTokens.WindowPadding),
        verticalArrangement = Arrangement.spacedBy(OpenTokens.GapMin),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
        ) {
            OpenGhostButton(
                text = copy.back,
                onClick = onBack,
                contentDescription = copy.privacyBackDesc,
            )
            Text(
                text = copy.privacyRow,
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
                modifier = Modifier.weight(1f),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = copy.privacyPanelBody,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightRegular,
                color = OpenTokens.Ink2,
                textAlign = TextAlign.Start,
            )
        }
    }
}
