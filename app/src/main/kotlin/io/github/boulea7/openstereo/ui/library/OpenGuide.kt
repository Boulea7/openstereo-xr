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
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.ui.components.OpenGlassCard
import io.github.boulea7.openstereo.ui.components.OpenIconButton
import io.github.boulea7.openstereo.ui.components.OpenIcons
import io.github.boulea7.openstereo.ui.components.OpenPrimaryButton

/**
 * W1 首启引导卡（WP5）：内联在滚动列中，**不使用遮罩 / 模态**，不阻断任何操作；
 * 「不再提示」与右上关闭都写 `guideDismissed=true`（控制器持久化到检查点）。
 */
@Composable
fun OpenGuide(
    copy: OpenCopy,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OpenGlassCard(
        modifier = modifier.fillMaxWidth(),
        fill = OpenTokens.GlassCard,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
        ) {
            OpenGuideGlyph()
            Text(
                text = copy.guideBody,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightRegular,
                color = OpenTokens.Ink2,
                modifier = Modifier.weight(1f),
            )
            OpenIconButton(
                icon = OpenIcons.Close,
                contentDescription = copy.guideCloseDesc,
                onClick = onDismiss,
                iconSize = 20,
            )
        }
        OpenPrimaryButton(
            text = copy.guideDismiss,
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = OpenTokens.Space12),
            contentDescription = copy.guideDismiss,
        )
    }
}

/** 引导卡左侧的冷青双眼 glyph（装饰，无语义）。 */
@Composable
private fun OpenGuideGlyph() {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(OpenTokens.Cyan.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = OpenIcons.EyePair,
            contentDescription = null,
            tint = OpenTokens.CyanStrong,
            modifier = Modifier.size(26.dp),
        )
    }
}
