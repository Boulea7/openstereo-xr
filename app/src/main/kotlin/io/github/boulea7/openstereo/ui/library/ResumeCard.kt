package io.github.boulea7.openstereo.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.ui.components.OpenGhostButton
import io.github.boulea7.openstereo.ui.components.OpenGlassCard
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenPrimaryButton

/**
 * W1 最近恢复卡（WP5）：有 [OpenResumeEntry] 记录时才渲染（无记录不占位）。
 * 「重新打开」走控制器 `resumeLast()`（内部先做持久 URI 授权校验，失效置
 * `uri_expired` 错误横幅）；「知道了」仅本会话隐藏卡片（`dismissResumeCard`），
 * 存储记录保留。
 */
@Composable
fun ResumeCard(
    entry: OpenResumeEntry,
    copy: OpenCopy,
    onResume: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OpenGlassCard(
        modifier = modifier.fillMaxWidth(),
        fill = OpenTokens.GlassElevated,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space16),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(OpenTokens.PrimaryFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OpenIcons.Play,
                    contentDescription = null,
                    tint = OpenTokens.Paper2,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(OpenTokens.Space4),
            ) {
                Text(
                    text = copy.resumeCardTitle,
                    fontSize = OpenTokens.MetaSize,
                    fontWeight = OpenTokens.WeightBold,
                    color = OpenTokens.CyanStrong,
                )
                Text(
                    text = copy.resumeContinue(entry.title.ifBlank { entry.uri }),
                    fontSize = OpenTokens.BodySize,
                    fontWeight = OpenTokens.WeightSemibold,
                    color = OpenTokens.Ink1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = OpenTokens.Space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
        ) {
            OpenGhostButton(
                text = copy.resumeDismiss,
                onClick = onDismiss,
                contentDescription = copy.resumeDismiss,
            )
            OpenPrimaryButton(
                text = copy.resumeReopen,
                onClick = onResume,
                leadingIcon = OpenIcons.Play,
                contentDescription = copy.resumeReopen,
            )
        }
    }
}
