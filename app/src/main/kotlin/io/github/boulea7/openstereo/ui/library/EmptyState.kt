package io.github.boulea7.openstereo.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.ui.components.OpenGlassCard
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenPrimaryButton

/**
 * W1 空态（WP5）：本会话还没有打开任何媒体（且无恢复卡）时展示的引导卡，
 * 标题 + 说明 + 全宽「打开文件」CTA；下方仍保留内置样片网格作为零文件入口。
 */
@Composable
fun EmptyState(
    copy: OpenCopy,
    onOpenFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OpenGlassCard(
        modifier = modifier.fillMaxWidth(),
        fill = OpenTokens.GlassElevated,
        contentPadding = OpenTokens.Space24,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(OpenTokens.Cyan.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OpenIcons.OpenFile,
                    contentDescription = null,
                    tint = OpenTokens.CyanStrong,
                    modifier = Modifier.size(36.dp),
                )
            }
            Text(
                text = copy.libraryEmptyTitle,
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
                textAlign = TextAlign.Center,
            )
            Text(
                text = copy.libraryEmptyBody,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightRegular,
                color = OpenTokens.Ink2,
                textAlign = TextAlign.Center,
            )
            OpenPrimaryButton(
                text = copy.openFile,
                onClick = onOpenFile,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = OpenTokens.Space4),
                leadingIcon = OpenIcons.OpenFile,
                contentDescription = copy.openFile,
            )
        }
    }
}
