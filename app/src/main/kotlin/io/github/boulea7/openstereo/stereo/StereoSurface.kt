// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); adapted for half-resolution stereo aspect.
package io.github.boulea7.openstereo.stereo

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import com.pico.spatial.ui.design.stereoImage.StereoImage
import com.pico.spatial.ui.design.stereoImage.TextureLayout

/**
 * [frame] is a newly published bitmap: the full left view occupies the first half,
 * the full right view the second. Keep it immutable while the compositor uses it.
 * [previewPair] displays both views on a flat screen for inspection.
 */
@Composable
fun StereoSurface(frame: Bitmap?, modifier: Modifier = Modifier, previewPair: Boolean = false, eyeAspectScale: Float = 1f) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (frame != null && !frame.isRecycled && frame.width >= 2 && frame.width % 2 == 0) {
            val image = remember(frame) { frame.asImageBitmap() }
            val pairAspect = frame.width.toFloat() / frame.height * eyeAspectScale
            if (previewPair) {
                Image(image, contentDescription = null, modifier = Modifier.aspectRatio(pairAspect),
                    contentScale = ContentScale.FillBounds)
            } else {
                StereoImage(image, TextureLayout.SideBySide, Modifier.aspectRatio(pairAspect / 2f))
            }
        }
    }
}
