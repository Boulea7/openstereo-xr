package io.github.boulea7.openstereo.ui.legal

import android.content.Context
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.ui.components.OpenGhostButton
import io.github.boulea7.openstereo.ui.settings.SETTINGS_PANEL_WIDTH_DP

/** 一份随包许可文本的描述（路径相对 `app/src/main/assets/`）。 */
data class OpenLegalDoc(
    val assetPath: String,
    val title: String,
)

/** 许可文本加载接缝：生产读 Android assets，JVM 测试可传文件实现。 */
interface OpenLegalTextLoader {
    fun documents(): List<OpenLegalDoc>
    fun load(assetPath: String): String
}

/**
 * v0.1 随包四份许可（WP2 已复制到 `assets/model-licenses/`）：
 * MiDaS MIT、EfficientNet Apache-2.0、LiteRT NOTICES、归属说明。
 * 完整 THIRD_PARTY_NOTICES / 商店合规文本在 WP10 补齐。
 */
object OpenLegalDocs {
    val DOCUMENTS: List<OpenLegalDoc> = listOf(
        OpenLegalDoc("model-licenses/ZipDepth-MIT.txt", "ZipDepth Base — MIT License"),
        OpenLegalDoc("model-licenses/MiDaS-MIT.txt", "MiDaS v2.1 Small — MIT License"),
        OpenLegalDoc("model-licenses/EfficientNet-Apache-2.0.txt", "EfficientNet-Lite3 — Apache License 2.0"),
        OpenLegalDoc("model-licenses/LiteRT-NOTICES.txt", "Google LiteRT — Notices"),
        OpenLegalDoc("model-licenses/ATTRIBUTION.txt", "Model & asset attribution"),
    )
}

/** 生产加载器：从 APK assets 读取许可文本；缺失 / 解码失败返回空串（不崩溃）。 */
class AndroidAssetLegalLoader(private val context: Context) : OpenLegalTextLoader {
    private val appContext = context.applicationContext

    override fun documents(): List<OpenLegalDoc> = OpenLegalDocs.DOCUMENTS

    override fun load(assetPath: String): String = runCatching {
        appContext.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrDefault("")
}

/**
 * 法律 / 许可面板纯内容（挂在 Settings Subwindow 内，WP5）：
 * 先列随包许可文本，点选后滚动阅读全文；顶部返回设置，文内返回列表。
 * 截图测试不渲染本面板（WP5 截图只覆盖设置主页），WP10 补法律截图与全文重排。
 */
@Composable
fun LegalScreen(
    copy: OpenCopy,
    loader: OpenLegalTextLoader,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember { mutableStateOf<OpenLegalDoc?>(null) }
    val doc = selected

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
                contentDescription = copy.back,
            )
            Text(
                text = copy.legalTitle,
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
                modifier = Modifier.weight(1f),
            )
        }

        if (doc == null) {
            Text(
                text = copy.legalLicensesHeading,
                fontSize = OpenTokens.MetaSize,
                fontWeight = OpenTokens.WeightBold,
                color = OpenTokens.CyanStrong,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(OpenTokens.Space12),
            ) {
                loader.documents().forEach { item ->
                    OpenGhostButton(
                        text = item.title,
                        onClick = { selected = item },
                        modifier = Modifier.fillMaxWidth(),
                        contentDescription = item.title,
                        // 长许可名（如 EfficientNet-Lite3 — Apache License 2.0）
                        // 在窄面板内折两行完整显示，不省略截断。
                        maxLines = 2,
                    )
                }
            }
        } else {
            Text(
                text = doc.title,
                fontSize = OpenTokens.BodySize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = loader.load(doc.assetPath),
                    fontSize = OpenTokens.MetaSize,
                    fontWeight = OpenTokens.WeightRegular,
                    color = OpenTokens.Ink2,
                )
            }
            OpenGhostButton(
                text = copy.back,
                onClick = { selected = null },
                modifier = Modifier.fillMaxWidth(),
                contentDescription = copy.back,
            )
        }
    }
}
