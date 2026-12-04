// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
package io.github.boulea7.openstereo.media

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.Closeable
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Locale
import kotlin.math.max

private const val DEFAULT_FRAME_EDGE = 640
private const val MAX_FRAME_EDGE = 1920
// Some Android codecs create a full-size intermediate even for scaled frame requests.
private const val MAX_VIDEO_PIXELS = 12_000_000L

/** Open, request frames and close on the same background worker. The caller owns each returned bitmap. */
internal interface MediaInput : Closeable {
    val width: Int
    val height: Int
    val video: Boolean
    val hasAudio: Boolean
    val durationMs: Long
    fun frame(timeMs: Long, maxEdge: Int = DEFAULT_FRAME_EDGE): Bitmap
}

internal fun openMedia(context: Context, uri: Uri, videoHint: Boolean? = null): MediaInput {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT ||
        (uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE && uri.authority == context.packageName)) {
        "Choose a document or a bundled sample."
    }
    val resolver = context.applicationContext.contentResolver
    val isVideo = videoHint ?: resolver.getType(uri)?.lowercase(Locale.ROOT)?.let { mime ->
        when {
            mime.startsWith("video/") -> true
            mime.startsWith("image/") -> false
            else -> null
        }
    }
    if (isVideo == true) return openVideo(context, uri)
    try {
        return openImage(resolver, uri)
    } catch (e: IOException) {
        if (isVideo == false || e is InterruptedIOException) throw e
        // Document providers may report application/octet-stream for a valid video.
        return openVideo(context, uri)
    }
}

internal data class FrameSize(val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0) { "Invalid media dimensions." }
    }

    fun fitted(maxEdge: Int): FrameSize {
        require(maxEdge > 0) { "Frame edge must be positive." }
        val longest = max(width, height)
        val limit = maxEdge.coerceAtMost(MAX_FRAME_EDGE)
        if (longest <= limit) return this
        fun scale(n: Int): Int = ((n.toLong() * limit + longest / 2L) / longest).coerceAtLeast(1).toInt()
        return FrameSize(scale(width), scale(height))
    }

    fun rotated(degrees: Int) = if (Math.floorMod(degrees, 180) == 90) FrameSize(height, width) else this
}

internal fun frameTimeUs(timeMs: Long, durationMs: Long): Long {
    require(durationMs > 0) { "Video duration is unavailable." }
    return timeMs.coerceIn(0, minOf(durationMs - 1L, Long.MAX_VALUE / 1_000L)) * 1_000L
}

private fun checkDecodeActive() {
    if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Media read interrupted.")
}

private fun decodePhoto(
    source: ImageDecoder.Source,
    edge: Int,
    onSize: (FrameSize) -> Unit = {},
): Bitmap {
    checkDecodeActive()
    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        // ImageDecoder applies the encoded orientation, including mirrored EXIF variants.
        val size = FrameSize(info.size.width, info.size.height)
        onSize(size)
        val output = size.fitted(edge)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        decoder.setTargetSize(output.width, output.height)
    }.toSoftwareArgb()
}

private fun Bitmap.toSoftwareArgb(): Bitmap {
    if (Thread.currentThread().isInterrupted) {
        recycle()
        throw InterruptedIOException("Media read interrupted.")
    }
    if (config == Bitmap.Config.ARGB_8888) return this
    return try {
        copy(Bitmap.Config.ARGB_8888, false) ?: throw IOException("Could not allocate a preview frame.")
    } finally {
        recycle()
    }
}

private fun openImage(resolver: ContentResolver, uri: Uri): MediaInput {
    checkDecodeActive()
    val source = ImageDecoder.createSource(resolver, uri)
    lateinit var dimensions: FrameSize
    val first = decodePhoto(source, DEFAULT_FRAME_EDGE) { dimensions = it }
    return object : MediaInput {
        override val width = dimensions.width
        override val height = dimensions.height
        override val video = false
        override val hasAudio = false
        override val durationMs = 0L
        private var preview: Bitmap? = first

        override fun frame(timeMs: Long, maxEdge: Int): Bitmap {
            var cached = checkNotNull(preview) { "Media is closed." }
            checkDecodeActive()
            val output = dimensions.fitted(maxEdge)
            if (output.width > cached.width || output.height > cached.height) {
                val larger = decodePhoto(source, maxEdge)
                cached.recycle()
                preview = larger
                cached = larger
            }
            // Changing stereo strength or swapping eyes can request the same still many times.
            // The cached pixels stay valid when the caller recycles a previous returned frame.
            if (cached.width == output.width && cached.height == output.height) {
                return cached.copy(Bitmap.Config.ARGB_8888, false)
                    ?: throw IOException("Could not copy the preview frame.")
            }
            return Bitmap.createScaledBitmap(cached, output.width, output.height, true)
        }

        override fun close() {
            preview?.recycle()
            preview = null
        }
    }
}

internal fun supportsAudioTrack(format: MediaFormat): Boolean {
    val mime = format.getString(MediaFormat.KEY_MIME)?.lowercase(Locale.ROOT) ?: return false
    if (!mime.startsWith("audio/") || mime == "audio/" || mime == "audio/unknown") return false
    if (!mime.startsWith("audio/x-")) return true
    return try { MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format) != null }
        catch (_: RuntimeException) { false }
}

internal fun containsAudioTrack(asset: AssetFileDescriptor): Boolean {
    val extractor = MediaExtractor()
    try {
        if (asset.declaredLength >= 0) extractor.setDataSource(asset.fileDescriptor, asset.startOffset, asset.declaredLength)
        else extractor.setDataSource(asset.fileDescriptor)
        return (0 until extractor.trackCount).any { supportsAudioTrack(extractor.getTrackFormat(it)) }
    } finally {
        extractor.release()
    }
}

private fun openVideo(context: Context, uri: Uri): MediaInput {
    checkDecodeActive()
    val reader = MediaMetadataRetriever()
    try {
        val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
            ?: throw IOException("Could not open the selected video.")
        val audio = descriptor.use { asset ->
            if (asset.declaredLength >= 0) {
                reader.setDataSource(asset.fileDescriptor, asset.startOffset, asset.declaredLength)
            } else {
                reader.setDataSource(asset.fileDescriptor)
            }
            when (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)?.lowercase(Locale.ROOT)) {
                "yes", "true", "1" -> true
                "no", "false", "0" -> false
                else -> try { containsAudioTrack(asset) } catch (_: Exception) { false }
            }
        }
        fun metadata(key: Int) = reader.extractMetadata(key)
        val width = metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
        val height = metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
        val duration = metadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        if (width == null || height == null || width <= 0 || height <= 0 || duration <= 0) {
            throw IOException("Could not read a playable video track.")
        }
        if (width.toLong() * height > MAX_VIDEO_PIXELS) {
            throw IOException("This video exceeds the preview decoder's 12 megapixel frame limit.")
        }
        val rotation = metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val display = FrameSize(width, height).rotated(rotation)
        return object : MediaInput {
            override val width = display.width
            override val height = display.height
            override val video = true
            override val hasAudio = audio
            override val durationMs = duration
            private var closed = false
            private val params = MediaMetadataRetriever.BitmapParams().apply {
                preferredConfig = Bitmap.Config.ARGB_8888
            }

            override fun frame(timeMs: Long, maxEdge: Int): Bitmap {
                check(!closed) { "Media is closed." }
                checkDecodeActive()
                val size = display.fitted(maxEdge)
                // The platform applies track rotation before scaling to the display dimensions.
                val bitmap = reader.getScaledFrameAtTime(
                    frameTimeUs(timeMs, duration),
                    MediaMetadataRetriever.OPTION_CLOSEST,
                    size.width,
                    size.height,
                    params,
                ) ?: throw IOException("Could not decode the selected video frame.")
                return bitmap.toSoftwareArgb()
            }

            override fun close() {
                if (!closed) {
                    closed = true
                    reader.release()
                }
            }
        }
    } catch (failure: Throwable) {
        try {
            reader.release()
        } catch (closing: Exception) {
            failure.addSuppressed(closing)
        }
        throw failure
    }
}
