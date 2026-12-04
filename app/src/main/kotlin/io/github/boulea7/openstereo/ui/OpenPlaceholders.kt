package io.github.boulea7.openstereo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import io.github.boulea7.openstereo.i18n.OpenI18n
import io.github.boulea7.openstereo.tokens.OpenTokens
import io.github.boulea7.openstereo.tokens.openGlassSurface
import io.github.boulea7.openstereo.tokens.openHitTarget

/**
 * WP1 bilingual skeleton for W1 (main library window).
 *
 * Shows the cold-white glass brand shell and the seven skeleton copy keys.
 * The buttons are the future entry points (open file / adjust / settings);
 * their controllers and SAF launchers are wired in WP3/WP4. Every control
 * carries the 60dp [openHitTarget] and PICO design buttons keep the
 * gaze-hover + pinch / ray + trigger / keyboard focus input chain.
 */
@Composable
fun OpenLibraryPlaceholder() {
    val copy = remember { OpenI18n().copy }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(OpenTokens.WindowPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = copy.appName,
            fontSize = OpenTokens.DisplaySize,
            fontWeight = OpenTokens.WeightSemibold,
            color = OpenTokens.Ink1,
        )
        Text(
            text = copy.appTagline,
            fontSize = OpenTokens.BodySize,
            fontWeight = OpenTokens.WeightMedium,
            color = OpenTokens.Ink2,
        )
        Column(
            modifier = Modifier
                .padding(top = OpenTokens.Space8)
                .openGlassSurface(
                    shape = RoundedCornerShape(OpenTokens.RadiusPanel),
                    fill = OpenTokens.GlassWindow,
                )
                .padding(OpenTokens.CardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = copy.homeTitle,
                fontSize = OpenTokens.TitleSize,
                fontWeight = OpenTokens.WeightSemibold,
                color = OpenTokens.Ink1,
            )
            Button(onClick = { /* WP4: SAF media picker */ }, modifier = Modifier.openHitTarget()) {
                Text(text = copy.openFile)
            }
            Button(onClick = { /* WP3: adjust panel */ }, modifier = Modifier.openHitTarget()) {
                Text(text = copy.adjust)
            }
            Button(onClick = { /* WP3: settings subwindow */ }, modifier = Modifier.openHitTarget()) {
                Text(text = copy.settings)
            }
        }
    }
}

/**
 * WP1 bilingual skeleton for W2 (player window, `openstereo_player`).
 * The real projection / playback / control tree replaces this in WP5/WP6;
 * the close action is wired to window dismissal when the navigator lands.
 */
@Composable
fun OpenPlayerPlaceholder() {
    val copy = remember { OpenI18n().copy }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(OpenTokens.WindowPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = copy.appName,
            fontSize = OpenTokens.DisplaySize,
            fontWeight = OpenTokens.WeightSemibold,
            color = OpenTokens.Ink1,
        )
        Text(
            text = copy.homeTitle,
            fontSize = OpenTokens.TitleSize,
            fontWeight = OpenTokens.WeightMedium,
            color = OpenTokens.Ink2,
        )
        Button(onClick = { /* WP5: close player window */ }, modifier = Modifier.openHitTarget()) {
            Text(text = copy.close)
        }
    }
}
