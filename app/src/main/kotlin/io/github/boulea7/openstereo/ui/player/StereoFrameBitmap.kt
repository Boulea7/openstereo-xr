package io.github.boulea7.openstereo.ui.player

import android.graphics.Bitmap
import io.github.boulea7.openstereo.app.RenderedPair

/**
 * 把控制器发布的 SBS 像素对（[RenderedPair]：`width` 为单眼宽，pixels 长度
 * `2 * width * height`，每行左半 / 右半各一只眼）包装成 [Bitmap]：
 * 整幅 SBS 位图宽 = `2 * width`、高 = `height`，ARGB_8888。
 *
 * 该 Bitmap 交给 vendored [io.github.boulea7.openstereo.stereo.StereoSurface]：
 * 非对照模式经 PICO `StereoImage(TextureLayout.SideBySide)` 分眼，对照模式用
 * 普通 `Image` 显示完整 SBS。
 */
fun RenderedPair.toSbsBitmap(): Bitmap {
    val pairWidth = width * 2
    return Bitmap.createBitmap(pixels, pairWidth, height, Bitmap.Config.ARGB_8888)
}
