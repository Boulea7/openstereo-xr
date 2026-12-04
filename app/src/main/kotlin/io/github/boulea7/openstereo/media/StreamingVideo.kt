// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
package io.github.boulea7.openstereo.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException
import java.io.InterruptedIOException

private const val MAX_DECODED_PIXELS = 12_000_000L
private const val SEEK_GAP_US = 900_000L

private fun MediaFormat.integer(key: String, default: Int) = if (containsKey(key)) getInteger(key) else default

/** One selected, read-only video track. The decoder and every frame call belong to one worker. */
internal fun openStreamingVideo(context: Context, uri: Uri): StreamingVideo {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT ||
        (uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE && uri.authority == context.packageName))
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        val asset = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: throw IOException("Cannot open video.")
        asset.use {
            if (it.declaredLength >= 0) extractor.setDataSource(it.fileDescriptor, it.startOffset, it.declaredLength)
            else extractor.setDataSource(it.fileDescriptor)
        }
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        } ?: throw IOException("No video track.")
        val format = extractor.getTrackFormat(track)
        val width = format.getInteger(MediaFormat.KEY_WIDTH)
        val height = format.getInteger(MediaFormat.KEY_HEIGHT)
        if (width <= 0 || height <= 0 || width.toLong() * height > MAX_DECODED_PIXELS) throw IOException("Unsupported video dimensions.")
        val rotation = Math.floorMod(format.integer(MediaFormat.KEY_ROTATION, 0), 360)
        if (rotation % 90 != 0) throw IOException("Unsupported track orientation.")
        val color = YuvColors.from(format, null, width, height)
        val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        extractor.selectTrack(track)
        val origin = extractor.sampleTime.coerceAtLeast(0L)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: throw IOException("Missing video type."))
        codec = decoder
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        format.setInteger(MediaFormat.KEY_ROTATION, 0) // Byte-buffer output is rotated once during sampling.
        decoder.configure(format, null, null, 0)
        decoder.start()
        return StreamingVideo(extractor, decoder, rotation, origin, duration, color, width, height)
    } catch (error: Throwable) {
        runCatching { codec?.release() }
        runCatching { extractor.release() }
        throw error
    }
}

internal class StreamingVideo internal constructor(
    private val extractor: MediaExtractor,
    private val codec: MediaCodec,
    private val rotation: Int,
    private val originUs: Long,
    private val durationUs: Long,
    private val trackColor: YuvColors,
    private val width: Int,
    private val height: Int,
) : Closeable {
    private data class Output(val index: Int, val timeUs: Long, val color: YuvColors)

    private var current: Output? = null
    private var next: Output? = null
    private var inputEnded = false
    private var outputEnded = false
    private var closed = false
    private var lastTime = -1L
    private var color = trackColor
    private val info = MediaCodec.BufferInfo()
    private val sampler = YuvSampler(rotation)
    private var rendered: Output? = null
    private var renderedEdge = 0

    fun frame(timeMs: Long, maxEdge: Int): Bitmap {
        check(!closed) { "Video decoder closed." }
        require(maxEdge > 0)
        val maxTime = if (durationUs > 0) durationUs - 1 else Long.MAX_VALUE
        val relativeUs = timeMs.coerceIn(0L, (Long.MAX_VALUE - originUs) / 1_000L) * 1_000L
        val target = originUs + minOf(relativeUs, maxTime)
        if (lastTime >= 0 && (target < lastTime || target - lastTime > SEEK_GAP_US)) {
            releaseHeld()
            extractor.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            codec.flush()
            inputEnded = false
            outputEnded = false
        } else if (lastTime < 0 && target - originUs > SEEK_GAP_US) {
            // The codec has not consumed its initialization data yet. No flush is required.
            extractor.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        }
        lastTime = target
        val deadline = SystemClock.elapsedRealtime() + 3_000L
        var selected = current ?: readOutput(deadline) ?: throw IOException("No decoded video frame.")
        current = selected
        while (selected.timeUs < target) {
            val candidate = next ?: readOutput(deadline) ?: break
            if (candidate.timeUs > target) {
                next = candidate
                break
            }
            next = null
            codec.releaseOutputBuffer(selected.index, false)
            current = candidate
            selected = candidate
        }
        if (rendered !== selected || renderedEdge != maxEdge) {
            val image = codec.getOutputImage(selected.index) ?: throw IOException("Decoder does not expose readable YUV frames.")
            image.use { sampler.sample(it, maxEdge, selected.color) }
            rendered = selected
            renderedEdge = maxEdge
        }
        return sampler.bitmap()
    }

    // Keep feeding compressed packets while draining codec output in presentation order.
    private fun readOutput(deadline: Long): Output? {
        while (!outputEnded) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Video decode interrupted.")
            if (SystemClock.elapsedRealtime() >= deadline) throw IOException("Timed out decoding video frame.")
            feedInput()
            val index = codec.dequeueOutputBuffer(info, 3_000L)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                color = YuvColors.from(codec.outputFormat, trackColor, width, height)
            } else if (index >= 0) {
                outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                if (info.size > 0 && info.flags and (MediaCodec.BUFFER_FLAG_CODEC_CONFIG or MediaCodec.BUFFER_FLAG_DECODE_ONLY) == 0) {
                    return Output(index, info.presentationTimeUs, color)
                }
                codec.releaseOutputBuffer(index, false)
            }
        }
        return null
    }

    private fun feedInput() {
        repeat(6) {
            if (inputEnded) return
            val index = codec.dequeueInputBuffer(0)
            if (index < 0) return
            if (extractor.sampleTrackIndex < 0) {
                codec.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                inputEnded = true
                return
            }
            val packet = codec.getInputBuffer(index) ?: throw IOException("Missing codec input buffer.")
            packet.clear()
            if (extractor.sampleSize > packet.remaining()) throw IOException("Compressed packet exceeds decoder capacity.")
            val flags = extractor.sampleFlags
            if (flags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED != 0) throw IOException("Protected video track.")
            val bytes = extractor.readSampleData(packet, 0)
            if (bytes < 0) throw IOException("Unreadable video packet.")
            val partial = if (flags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0) MediaCodec.BUFFER_FLAG_PARTIAL_FRAME else 0
            val key = if (flags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            codec.queueInputBuffer(index, 0, bytes, extractor.sampleTime, partial or key)
            extractor.advance()
        }
    }

    private fun releaseHeld() {
        current?.let { codec.releaseOutputBuffer(it.index, false) }
        next?.let { codec.releaseOutputBuffer(it.index, false) }
        current = null
        next = null
        rendered = null
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { releaseHeld() }
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { extractor.release() }
    }
}

/** Fixed-point Y'CbCr matrices. Keep full-range sources full-range and use the stream's primaries. */
internal class YuvColors private constructor(val range: Int, val standard: Int, coefficients: IntArray) {
    val y = IntArray(256) { (it - if (range == MediaFormat.COLOR_RANGE_FULL) 0 else 16) * coefficients[0] + 128 }
    val redV = IntArray(256) { (it - 128) * coefficients[1] }
    val greenU = IntArray(256) { (it - 128) * coefficients[2] }
    val greenV = IntArray(256) { (it - 128) * coefficients[3] }
    val blueU = IntArray(256) { (it - 128) * coefficients[4] }

    companion object {
        fun from(format: MediaFormat, fallback: YuvColors?, width: Int, height: Int): YuvColors {
            val transfer = format.integer(MediaFormat.KEY_COLOR_TRANSFER, 0)
            if (transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG) {
                throw IOException("HDR requires the platform preview path.")
            }
            val standard = format.integer(MediaFormat.KEY_COLOR_STANDARD, 0).takeIf { it > 0 }
                ?: fallback?.standard ?: if (width >= 1280 || height > 576) MediaFormat.COLOR_STANDARD_BT709 else MediaFormat.COLOR_STANDARD_BT601_NTSC
            val range = format.integer(MediaFormat.KEY_COLOR_RANGE, 0).takeIf { it > 0 }
                ?: fallback?.range ?: MediaFormat.COLOR_RANGE_LIMITED
            if (fallback?.range == range && fallback.standard == standard) return fallback
            val full = range == MediaFormat.COLOR_RANGE_FULL
            val coefficients = when (standard) {
                MediaFormat.COLOR_STANDARD_BT709 -> if (full) intArrayOf(256,403,48,120,475) else intArrayOf(298,459,55,136,541)
                MediaFormat.COLOR_STANDARD_BT2020 -> if (full) intArrayOf(256,377,42,146,482) else intArrayOf(298,430,48,167,548)
                else -> if (full) intArrayOf(256,359,88,183,454) else intArrayOf(298,409,100,208,516)
            }
            return YuvColors(range, standard, coefficients)
        }
    }
}

/** Copy only the selected rows of each plane; no full-resolution ARGB or repacked YUV intermediate. */
private class YuvSampler(private val rotation: Int) {
    private var colors = IntArray(0)
    private var display = FrameSize(1, 1)

    private class PlaneRows(plane: Image.Plane, firstX: Int, lastX: Int) {
        val step = plane.pixelStride
        private val source = plane.buffer
        private val stride = plane.rowStride
        private val origin = source.position().toLong() + firstX.toLong() * step
        private var lastY = -1
        val bytes: ByteArray
        init {
            if (step !in 1..4 || stride <= 0) throw IOException("Unsupported YUV plane stride.")
            bytes = ByteArray((lastX - firstX) * step + 1)
        }
        fun read(row: Int) {
            if (row == lastY) return
            val start = origin + row.toLong() * stride
            if (start < 0 || start + bytes.size > source.limit()) throw IOException("Truncated YUV plane.")
            source.position(start.toInt())
            source.get(bytes)
            lastY = row
        }
    }

    fun sample(image: Image, edge: Int, matrix: YuvColors) {
        val crop = image.cropRect
        if (image.format != ImageFormat.YUV_420_888 || crop.isEmpty || crop.left < 0 || crop.top < 0 ||
            crop.right > image.width || crop.bottom > image.height || image.width.toLong() * image.height > MAX_DECODED_PIXELS) {
            throw IOException("Unsupported decoded image layout.")
        }
        val planes = image.planes
        if (planes.size != 3) throw IOException("Expected three YUV planes.")
        val size = FrameSize(crop.width(), crop.height()).fitted(edge)
        val w = size.width
        val h = size.height
        display = size.rotated(rotation)
        if (colors.size != w * h) colors = IntArray(w * h)
        val y = PlaneRows(planes[0], crop.left, crop.right - 1)
        val u = PlaneRows(planes[1], crop.left / 2, (crop.right - 1) / 2)
        val v = PlaneRows(planes[2], crop.left / 2, (crop.right - 1) / 2)
        val yColumns = IntArray(w)
        val uColumns = IntArray(w)
        val vColumns = IntArray(w)
        for (x in 0 until w) {
            val rawX = crop.left + ((2L * x + 1) * crop.width() / (2L * w)).toInt()
            val chroma = rawX / 2 - crop.left / 2
            yColumns[x] = (rawX - crop.left) * y.step
            uColumns[x] = chroma * u.step
            vColumns[x] = chroma * v.step
        }
        val increment = when (rotation) { 90 -> h; 180 -> -1; 270 -> -h; else -> 1 }
        for (row in 0 until h) {
            val rawY = crop.top + ((2L * row + 1) * crop.height() / (2L * h)).toInt()
            y.read(rawY)
            u.read(rawY / 2)
            v.read(rawY / 2)
            var out = when (rotation) {
                90 -> h - 1 - row
                180 -> (h - row) * w - 1
                270 -> (w - 1) * h + row
                else -> row * w
            }
            for (x in 0 until w) {
                val luma = matrix.y[y.bytes[yColumns[x]].toInt() and 255]
                val cb = u.bytes[uColumns[x]].toInt() and 255
                val cr = v.bytes[vColumns[x]].toInt() and 255
                val red = ((luma + matrix.redV[cr]) shr 8).coerceIn(0, 255)
                val green = ((luma - matrix.greenU[cb] - matrix.greenV[cr]) shr 8).coerceIn(0, 255)
                val blue = ((luma + matrix.blueU[cb]) shr 8).coerceIn(0, 255)
                colors[out] = (255 shl 24) or (red shl 16) or (green shl 8) or blue
                out += increment
            }
        }
    }

    fun bitmap(): Bitmap = Bitmap.createBitmap(colors, display.width, display.height, Bitmap.Config.ARGB_8888)
}
