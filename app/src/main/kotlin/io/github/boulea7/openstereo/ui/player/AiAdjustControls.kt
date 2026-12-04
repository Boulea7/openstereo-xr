package io.github.boulea7.openstereo.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.OpenState
import io.github.boulea7.openstereo.i18n.OpenCopy
import io.github.boulea7.openstereo.stereo.SourceLayout
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.ui.components.OpenGhostButton
import io.github.boulea7.openstereo.ui.components.OpenSliderRow
import io.github.boulea7.openstereo.ui.components.OpenSwitchRow
import kotlin.math.roundToInt

internal fun SourceLayout.label(copy: OpenCopy): String = when (this) {
    SourceLayout.MONO -> copy.mono
    SourceLayout.SBS -> copy.sbs
    SourceLayout.HALF_SBS -> copy.halfSbs
    SourceLayout.TOP_BOTTOM -> copy.topBottom
    SourceLayout.HALF_TOP_BOTTOM -> copy.halfTopBottom
    SourceLayout.SPATIAL -> copy.spatialPreview
}

@Composable
internal fun AiAdjustControls(state: OpenState, copy: OpenCopy, actions: AdjustActions) {
    var showLayouts by remember(state.uri) { mutableStateOf(false) }
    val layout = state.sourceLayout
    val selection = if (state.layoutOverride == null) "${copy.layoutAuto} · ${layout.label(copy)}" else layout.label(copy)
    Column(verticalArrangement = Arrangement.spacedBy(OpenTokens.GapMin)) {
        OpenGhostButton(
            text = "${copy.layout} · $selection",
            onClick = { showLayouts = !showLayouts }, modifier = Modifier.fillMaxWidth(), maxLines = 2,
        )
        if (showLayouts) {
            val choices = listOf(null, SourceLayout.MONO, SourceLayout.SBS, SourceLayout.HALF_SBS,
                SourceLayout.TOP_BOTTOM, SourceLayout.HALF_TOP_BOTTOM)
            for (choice in choices) {
                if (choice == SourceLayout.MONO && state.detectedLayout != SourceLayout.MONO) continue
                OpenGhostButton(
                    text = choice?.label(copy) ?: copy.layoutAuto,
                    onClick = { actions.onLayout(choice); showLayouts = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (layout == SourceLayout.MONO) {
            OpenSwitchRow(copy.aiConversion, state.conversionEnabled, actions.onConversion, enabled = state.uri != null)
        }
        if (state.converting) {
            OpenSliderRow(
                label = copy.convergence, value = state.convergence, range = 0f..1f,
                valueText = copy.strengthPercent((state.convergence * 100).roundToInt()),
                onValueChange = actions.onConvergence, onValueChangeFinished = actions.onConvergenceCommit,
                onKeyAdjust = { delta, _ ->
                    actions.onConvergence((state.convergence + delta).coerceIn(0f, 1f))
                    actions.onConvergenceCommit()
                },
            )
            if (state.isVideo && state.depthMode == DepthMode.MODEL) {
                OpenSwitchRow(copy.temporalSmooth, state.temporalSmooth, actions.onTemporalSmooth)
            }
            if (state.depthMode == DepthMode.MODEL && state.modelBackend != null && state.inferenceP95Ms != null) {
                val timing = "${copy.modelStats} P50 ${state.inferenceP50Ms} ms · P95 ${state.inferenceP95Ms} ms"
                val warp = "${copy.warpTime} ${state.warpMs} ms"
                val rate = if (state.isVideo && state.depthFps > 0f) " · ${copy.depthRate} ${state.depthFps.roundToInt()} fps" else ""
                Text(text = "$timing\n$warp$rate", color = OpenTokens.Ink2, fontSize = OpenTokens.MetaSize)
            }
        }
    }
}
