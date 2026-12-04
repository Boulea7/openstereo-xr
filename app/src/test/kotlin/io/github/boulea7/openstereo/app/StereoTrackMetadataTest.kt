package io.github.boulea7.openstereo.app

import io.github.boulea7.openstereo.media.stereoTrackLayout
import io.github.boulea7.openstereo.stereo.SourceLayout
import org.junit.Assert.*
import org.junit.Test
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.file.Files

class StereoTrackMetadataTest {
    private fun box(type: String, payload: ByteArray) = ByteBuffer.allocate(8 + payload.size)
        .putInt(8 + payload.size).put(type.toByteArray(Charsets.US_ASCII)).put(payload).array()

    private fun inspect(bytes: ByteArray): SourceLayout? {
        val file = Files.createTempFile("stereo-box", ".mp4")
        return try {
            Files.write(file, bytes)
            RandomAccessFile(file.toFile(), "r").use { stereoTrackLayout(it.channel, 0, it.length()) }
        } finally {
            Files.delete(file)
        }
    }

    @Test fun readsStereoModeWithinAVisualSampleEntry() {
        val stereo = box("st3d", byteArrayOf(0, 0, 0, 0, 2))
        val sample = box("avc1", ByteArray(78) + stereo)
        val track = box("stsd", ByteArray(8) + sample)
        assertEquals(SourceLayout.SBS, inspect(box("moov", box("trak", track))))
        assertEquals(SourceLayout.TOP_BOTTOM, inspect(box("st3d", byteArrayOf(0, 0, 0, 0, 1))))
    }

    @Test fun unknownSpatialLayoutBypassesDepthAndMdatBytesAreNeverParsed() {
        val spatial = box("vexu", box("eyes", byteArrayOf()))
        assertEquals(SourceLayout.SPATIAL, inspect(spatial))
        assertNull(inspect(box("mdat", spatial)))
        assertNull(inspect(byteArrayOf(0, 0, 0, 1) + "moov".toByteArray() + ByteArray(8) { -1 }))
    }
}
