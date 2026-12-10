package com.beatly.app.core.data.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class Mp3PcmEncoderTest {
    @Test fun pcmBecomesMpegLayerThreeAtStreamingAndVoiceSampleRates() {
        for ((sampleRate, channels) in listOf(44_100 to 2, 48_000 to 2, 16_000 to 1)) {
            val pcm = ByteBuffer.allocate(sampleRate * channels * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            for (index in 0 until sampleRate) {
                val sample = (12_000 * sin(2 * PI * 440 * index / sampleRate)).toInt().toShort()
                repeat(channels) { pcm.putShort(sample) }
            }
            pcm.flip()
            val output = File.createTempFile("encoded", ".mp3")
            try {
                output.outputStream().use { stream ->
                    Mp3PcmEncoder(sampleRate, channels, false, stream).use { encoder ->
                        encoder.write(pcm)
                        encoder.finish()
                    }
                }
                assertTrue("Empty audio at $sampleRate Hz", output.length() > 2_000)
                assertTrue("Expected MPEG Layer III at $sampleRate Hz", AudioTagger.isMp3(output))
            } finally {
                output.delete()
            }
        }
    }

    @Test fun id3MetadataDoesNotMistakeAdtsForMp3() {
        val file = File.createTempFile("tagged-aac", ".aac")
        try {
            file.writeBytes("ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, 0, 0) +
                byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0x50, 0x80.toByte()))
            assertFalse(AudioTagger.isMp3(file))
        } finally {
            file.delete()
        }
    }
}
