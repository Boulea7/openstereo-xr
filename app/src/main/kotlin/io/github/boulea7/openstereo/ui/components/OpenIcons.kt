package io.github.boulea7.openstereo.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin
/**
 * OpenStereo 自绘矢量图标集（WP5）。
 *
 * 视觉契约：全部为 24dp 视口原创线性/实心 Vector，描边 1.8–2.2dp、圆角端点，
 * 不使用 emoji，也不引用任何第三方图标 IP / 品牌字形。路径颜色统一用
 * [Color.White] 占位，调用方经 PICO/Compose `Icon(tint = …)` 着成冷墨或奶白。
 *
 * 必需十枚（WP5 任务书）：[Film] / [Photo] / [DepthLayers] / [Swap] /
 * [EyePair] / [Play] / [Pause] / [Mute] / [Settings] / [Close]；
 * 另补 [VolumeOn]（静音态切换）、[Adjust]（调整面板）、[OpenFile]（主 CTA）。
 */
object OpenIcons {

    private fun strokeStyle(width: Float = 1.9f) = SolidColor(Color.White) to width

    /** 胶片：片框 + 上下齿孔 + 中央播放三角。 */
    val Film: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenFilm",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle().first,
            strokeLineWidth = strokeStyle().second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // 外片框。
            moveTo(3.5f, 4.5f)
            lineTo(20.5f, 4.5f)
            lineTo(20.5f, 19.5f)
            lineTo(3.5f, 19.5f)
            close()
            // 上下齿孔分隔线。
            moveTo(3.5f, 8.2f)
            lineTo(20.5f, 8.2f)
            moveTo(3.5f, 15.8f)
            lineTo(20.5f, 15.8f)
            // 齿孔（短竖线）。
            moveTo(7f, 4.5f); lineTo(7f, 8.2f)
            moveTo(12f, 4.5f); lineTo(12f, 8.2f)
            moveTo(17f, 4.5f); lineTo(17f, 8.2f)
            moveTo(7f, 15.8f); lineTo(7f, 19.5f)
            moveTo(12f, 15.8f); lineTo(12f, 19.5f)
            moveTo(17f, 15.8f); lineTo(17f, 19.5f)
        }.path(fill = SolidColor(Color.White)) {
            // 中央播放三角。
            moveTo(10.2f, 10.2f)
            lineTo(14.6f, 12f)
            lineTo(10.2f, 13.8f)
            close()
        }.build()
    }

    /** 照片：画框 + 远山 + 太阳。 */
    val Photo: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenPhoto",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle().first,
            strokeLineWidth = strokeStyle().second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.5f, 5f)
            lineTo(20.5f, 5f)
            lineTo(20.5f, 19f)
            lineTo(3.5f, 19f)
            close()
            // 远山。
            moveTo(5.5f, 16.5f)
            lineTo(10f, 11f)
            lineTo(13f, 14.2f)
            lineTo(15.2f, 11.6f)
            lineTo(18.5f, 16.5f)
            close()
            // 太阳。
            moveTo(16.6f, 8.6f)
            arcTo(1.3f, 1.3f, 0f, false, true, 19.2f, 8.6f)
            arcTo(1.3f, 1.3f, 0f, false, true, 16.6f, 8.6f)
            close()
        }.build()
    }

    /** 深度分层：三层堆叠菱形（近/中/远）。 */
    val DepthLayers: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenDepthLayers",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.8f).first,
            strokeLineWidth = strokeStyle(1.8f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // 顶层实心感菱形（描边）。
            moveTo(12f, 3.5f)
            lineTo(19.5f, 7.5f)
            lineTo(12f, 11.5f)
            lineTo(4.5f, 7.5f)
            close()
            // 中层折线。
            moveTo(4.5f, 12f)
            lineTo(12f, 16f)
            lineTo(19.5f, 12f)
            // 底层折线。
            moveTo(4.5f, 16.5f)
            lineTo(12f, 20.5f)
            lineTo(19.5f, 16.5f)
        }.build()
    }

    /** 交换双眼：上方向右、下方向左的双向箭头。 */
    val Swap: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenSwap",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.9f).first,
            strokeLineWidth = strokeStyle(1.9f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // 上：向右。
            moveTo(4f, 8f)
            lineTo(18f, 8f)
            moveTo(14.5f, 4.5f)
            lineTo(18f, 8f)
            lineTo(14.5f, 11.5f)
            // 下：向左。
            moveTo(20f, 16f)
            lineTo(6f, 16f)
            moveTo(9.5f, 12.5f)
            lineTo(6f, 16f)
            lineTo(9.5f, 19.5f)
        }.build()
    }

    /** 双眼对：左右两枚杏仁眼 + 双瞳（立体语义）。 */
    val EyePair: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenEyePair",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.7f).first,
            strokeLineWidth = strokeStyle(1.7f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(2.6f, 12f)
            quadTo(7.6f, 7.6f, 12.6f, 12f)
            quadTo(7.6f, 16.4f, 2.6f, 12f)
            close()
            moveTo(11.4f, 12f)
            quadTo(16.4f, 7.6f, 21.4f, 12f)
            quadTo(16.4f, 16.4f, 11.4f, 12f)
            close()
        }.path(fill = SolidColor(Color.White)) {
            moveTo(7.6f, 10.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 7.6f, 13.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 7.6f, 10.5f)
            close()
            moveTo(16.4f, 10.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 16.4f, 13.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 16.4f, 10.5f)
            close()
        }.build()
    }

    /** 播放：实心右向三角。 */
    val Play: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenPlay",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(fill = SolidColor(Color.White)) {
            moveTo(8f, 5.2f)
            lineTo(19.2f, 12f)
            lineTo(8f, 18.8f)
            close()
        }.build()
    }

    /** 暂停：两根圆角竖条。 */
    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenPause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 3.4f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(9f, 6f)
            lineTo(9f, 18f)
            moveTo(15f, 6f)
            lineTo(15f, 18f)
        }.build()
    }

    /** 静音：扬声器 + 右侧 X。 */
    val Mute: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenMute",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.9f).first,
            strokeLineWidth = strokeStyle(1.9f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // 扬声器。
            moveTo(4f, 9.5f)
            lineTo(8f, 9.5f)
            lineTo(13f, 5.5f)
            lineTo(13f, 18.5f)
            lineTo(8f, 14.5f)
            lineTo(4f, 14.5f)
            close()
            // 静音 X。
            moveTo(16.2f, 9.2f)
            lineTo(21f, 14.8f)
            moveTo(21f, 9.2f)
            lineTo(16.2f, 14.8f)
        }.build()
    }

    /** 有声：扬声器 + 两道声波。 */
    val VolumeOn: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenVolumeOn",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.9f).first,
            strokeLineWidth = strokeStyle(1.9f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(4f, 9.5f)
            lineTo(8f, 9.5f)
            lineTo(13f, 5.5f)
            lineTo(13f, 18.5f)
            lineTo(8f, 14.5f)
            lineTo(4f, 14.5f)
            close()
            // 声波。
            moveTo(16f, 9.5f)
            quadTo(18.2f, 12f, 16f, 14.5f)
            moveTo(18.4f, 7.4f)
            quadTo(21.6f, 12f, 18.4f, 16.6f)
        }.build()
    }

    /** 设置齿轮：齿环 + 中心轴（程序化 8 齿，纯矢量）。 */
    val Settings: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenSettings",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2.3f,
            strokeLineCap = StrokeCap.Round,
        ) {
            // 8 个轮齿（径向短线）。
            for (i in 0 until 8) {
                val angle = Math.toRadians((i * 45).toDouble())
                val dx = cos(angle).toFloat()
                val dy = sin(angle).toFloat()
                moveTo(12f + dx * 7.4f, 12f + dy * 7.4f)
                lineTo(12f + dx * 10.2f, 12f + dy * 10.2f)
            }
        }.path(
            fill = null,
            stroke = strokeStyle(1.8f).first,
            strokeLineWidth = strokeStyle(1.8f).second,
        ) {
            // 齿环。
            moveTo(12f, 5.6f)
            arcTo(6.4f, 6.4f, 0f, false, true, 12f, 18.4f)
            arcTo(6.4f, 6.4f, 0f, false, true, 12f, 5.6f)
            close()
            // 中心轴。
            moveTo(12f, 9.6f)
            arcTo(2.4f, 2.4f, 0f, false, true, 12f, 14.4f)
            arcTo(2.4f, 2.4f, 0f, false, true, 12f, 9.6f)
            close()
        }.build()
    }

    /** 关闭 X。 */
    val Close: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenClose",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(2f).first,
            strokeLineWidth = strokeStyle(2f).second,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }.build()
    }

    /** 信息：圆环 + i（关于 / 许可入口）。 */
    val Info: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenInfo",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.9f).first,
            strokeLineWidth = strokeStyle(1.9f).second,
        ) {
            moveTo(12f, 3.6f)
            arcTo(8.4f, 8.4f, 0f, false, true, 12f, 20.4f)
            arcTo(8.4f, 8.4f, 0f, false, true, 12f, 3.6f)
            close()
            moveTo(12f, 10.6f)
            lineTo(12f, 16.4f)
        }.path(fill = SolidColor(Color.White)) {
            moveTo(12f, 7.4f)
            arcTo(1.25f, 1.25f, 0f, false, true, 12f, 9.9f)
            arcTo(1.25f, 1.25f, 0f, false, true, 12f, 7.4f)
            close()
        }.build()
    }

    /** 警告：三角 + 感叹号（错误横幅）。 */
    val Alert: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenAlert",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.9f).first,
            strokeLineWidth = strokeStyle(1.9f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 4f)
            lineTo(21.5f, 19.5f)
            lineTo(2.5f, 19.5f)
            close()
            moveTo(12f, 9.5f)
            lineTo(12f, 14f)
        }.path(fill = SolidColor(Color.White)) {
            moveTo(12f, 16.6f)
            arcTo(1.15f, 1.15f, 0f, false, true, 12f, 18.9f)
            arcTo(1.15f, 1.15f, 0f, false, true, 12f, 16.6f)
            close()
        }.build()
    }

    /** 调整：三条滑块轨道 + 旋钮。 */
    val Adjust: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenAdjust",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.8f).first,
            strokeLineWidth = strokeStyle(1.8f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3f, 6f); lineTo(9.2f, 6f)
            moveTo(14.8f, 6f); lineTo(21f, 6f)
            moveTo(9.2f, 6f)
            arcTo(2.8f, 2.8f, 0f, false, true, 14.8f, 6f)
            arcTo(2.8f, 2.8f, 0f, false, true, 9.2f, 6f)
            close()
            moveTo(3f, 12f); lineTo(13.2f, 12f)
            moveTo(18.8f, 12f); lineTo(21f, 12f)
            moveTo(13.2f, 12f)
            arcTo(2.8f, 2.8f, 0f, false, true, 18.8f, 12f)
            arcTo(2.8f, 2.8f, 0f, false, true, 13.2f, 12f)
            close()
            moveTo(3f, 18f); lineTo(5.2f, 18f)
            moveTo(10.8f, 18f); lineTo(21f, 18f)
            moveTo(5.2f, 18f)
            arcTo(2.8f, 2.8f, 0f, false, true, 10.8f, 18f)
            arcTo(2.8f, 2.8f, 0f, false, true, 5.2f, 18f)
            close()
        }.build()
    }

    /** 打开文件：文件夹 + 向上箭头（主 CTA 前导）。 */
    val OpenFile: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenOpenFile",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = strokeStyle(1.9f).first,
            strokeLineWidth = strokeStyle(1.9f).second,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // 文件夹。
            moveTo(3f, 7f)
            lineTo(9f, 7f)
            lineTo(11f, 9.5f)
            lineTo(21f, 9.5f)
            lineTo(21f, 19f)
            lineTo(3f, 19f)
            close()
            // 向上箭头。
            moveTo(12f, 17f)
            lineTo(12f, 11.5f)
            moveTo(9.2f, 14.3f)
            lineTo(12f, 11.5f)
            lineTo(14.8f, 14.3f)
        }.build()
    }

    /** 品牌 mark：冷青双眼 + 玻璃片（顶栏矢量标识）。 */
    val BrandMark: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenBrandMark",
            defaultWidth = 32.dp,
            defaultHeight = 32.dp,
            viewportWidth = 32f,
            viewportHeight = 32f,
        ).path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // 玻璃片外框。
            moveTo(4f, 6f)
            lineTo(28f, 6f)
            lineTo(28f, 26f)
            lineTo(4f, 26f)
            close()
            // 双眼。
            moveTo(8f, 16f)
            quadTo(12f, 12.4f, 16f, 16f)
            quadTo(12f, 19.6f, 8f, 16f)
            close()
            moveTo(16f, 16f)
            quadTo(20f, 12.4f, 24f, 16f)
            quadTo(20f, 19.6f, 16f, 16f)
            close()
        }.path(fill = SolidColor(Color.White)) {
            moveTo(12f, 14.9f)
            arcTo(1.1f, 1.1f, 0f, false, true, 12f, 17.1f)
            arcTo(1.1f, 1.1f, 0f, false, true, 12f, 14.9f)
            close()
            moveTo(20f, 14.9f)
            arcTo(1.1f, 1.1f, 0f, false, true, 20f, 17.1f)
            arcTo(1.1f, 1.1f, 0f, false, true, 20f, 14.9f)
            close()
        }.build()
    }
}
