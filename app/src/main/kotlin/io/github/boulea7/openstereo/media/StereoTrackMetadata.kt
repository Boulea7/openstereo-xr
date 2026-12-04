package io.github.boulea7.openstereo.media

import io.github.boulea7.openstereo.stereo.SourceLayout
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Read only ISO BMFF box headers and the five bytes of st3d. Never scan compressed media payloads. */
internal fun stereoTrackLayout(channel: FileChannel, start: Long, length: Long): SourceLayout? {
    if (start < 0 || length < 8 || start > Long.MAX_VALUE - length) return null
    val buffer = ByteBuffer.allocate(16)
    var headersLeft = 2048
    var protected = false
    fun read(at: Long, bytes: Int): Boolean {
        buffer.clear().limit(bytes)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, at + buffer.position()) <= 0) return false
        }
        buffer.flip()
        return true
    }
    fun boxes(first: Long, end: Long, level: Int): SourceLayout? {
        if (level > 12) return null
        var pos = first
        while (end - pos >= 8 && headersLeft-- > 0) {
            if (!read(pos, 8)) return null
            val shortSize = buffer.int.toLong() and 0xffffffffL
            val type = String(buffer.array(), 4, 4, Charsets.ISO_8859_1)
            val header = if (shortSize == 1L) 16 else 8
            val size = when (shortSize) {
                0L -> end - pos
                1L -> if (end - pos >= 16 && read(pos + 8, 8)) buffer.long else return null
                else -> shortSize
            }
            if (size < header || size > end - pos) return null
            val data = pos + header
            val next = pos + size
            when (type) {
                "st3d" -> if (next - data >= 5 && read(data, 5) && buffer.get(0).toInt() == 0) {
                    when (buffer.get(4).toInt()) {
                        1 -> return SourceLayout.TOP_BOTTOM
                        2 -> return SourceLayout.SBS
                        3 -> protected = true
                    }
                }
                "sv3d", "eyes", "lhvC", "hvc2", "hev2", "mvh1" -> protected = true
                "moov", "trak", "mdia", "minf", "stbl", "vexu" ->
                    boxes(data, next, level + 1)?.let { return it }
                "stsd" -> if (next - data >= 8) boxes(data + 8, next, level + 1)?.let { return it }
                "avc1", "avc3", "hvc1", "hev1", "av01", "vp09", "encv" ->
                    if (next - data >= 78) boxes(data + 78, next, level + 1)?.let { return it }
            }
            pos = next
        }
        return null
    }
    return boxes(start, start + length, 0) ?: if (protected) SourceLayout.SPATIAL else null
}
