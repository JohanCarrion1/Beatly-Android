package com.beatly.app.core.data.download

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.LameGlobalFlags
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer

/** Streaming PCM adapter for jump3r's LAME core, which does not require Java Sound on Android. */
internal class Mp3PcmEncoder(
    private val sampleRate: Int,
    private val channels: Int,
    private val floatingPoint: Boolean,
    private val output: OutputStream,
) : Closeable {
    private val lame = newEncoder()
    private val flags: LameGlobalFlags = lame.lame_init().apply {
        num_channels = minOf(channels, 2)
        in_samplerate = sampleRate
        mode = if (channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
        brate = when {
            sampleRate >= 32_000 -> if (channels > 1) 192 else 96
            sampleRate >= 16_000 -> 64
            else -> 32
        }
        quality = 3
        bWriteVbrTag = false
        write_id3tag_automatic = false
    }
    private val left = IntArray(1152)
    private val right = IntArray(left.size)
    private val encoded = ByteArray(9_000)
    private var samples = 0
    private var wroteAudio = false

    init {
        if (lame.lame_init_params(flags) < 0) {
            close()
            throw IOException("No se pudo iniciar la conversión a MP3")
        }
    }

    fun write(pcm: ByteBuffer) {
        val sampleBytes = if (floatingPoint) Float.SIZE_BYTES else Short.SIZE_BYTES
        if (pcm.remaining() % (channels * sampleBytes) != 0) throw IOException("Audio PCM incompleto")

        while (pcm.hasRemaining()) {
            val first = readSample(pcm)
            val second = if (channels > 1) readSample(pcm) else first
            if (channels > 2) {
                // Keep dialogue and other shared channels audible in a stereo export.
                var shared = 0L
                repeat(channels - 2) { shared += readSample(pcm) }
                val mix = shared / (channels - 2)
                left[samples] = ((first * 2L + mix) / 3).toInt()
                right[samples] = ((second * 2L + mix) / 3).toInt()
            } else {
                left[samples] = first
                right[samples] = second
            }
            samples++
            if (samples == left.size) encode()
        }
    }

    fun finish() {
        if (samples != 0) encode()
        if (!wroteAudio) throw IOException("La canción no contiene audio reproducible")
        writeEncoded(lame.lame_encode_flush(flags, encoded, 0, encoded.size))
    }

    override fun close() {
        lame.lame_close(flags)
    }

    private fun readSample(pcm: ByteBuffer): Int =
        if (floatingPoint) (pcm.float.coerceIn(-1f, 1f).toDouble() * Int.MAX_VALUE).toInt()
        else pcm.short.toInt() shl 16

    private fun encode() {
        writeEncoded(lame.lame_encode_buffer_int(flags, left, right, samples, encoded, 0, encoded.size))
        wroteAudio = true
        samples = 0
    }

    private fun writeEncoded(size: Int) {
        if (size < 0) throw IOException("No se pudo codificar el audio MP3")
        output.write(encoded, 0, size)
    }

    private companion object {
        fun newEncoder(): Lame {
            val encoder = Lame()
            val gain = GainAnalysis()
            val bits = BitStream()
            val presets = Presets()
            val tables = QuantizePVT()
            val quantizer = Quantize()
            val vbrTag = VBRTag()
            val version = Version()
            val tags = ID3Tag()
            val reservoir = Reservoir()
            val huffman = Takehiro()
            val decoder = MPGLib()
            val decoderInterface = Interface()
            val decoderCommon = Common()

            encoder.setModules(gain, bits, presets, tables, quantizer, vbrTag, version, tags, decoder)
            bits.setModules(gain, decoder, version, vbrTag)
            tags.setModules(bits, version)
            presets.setModules(encoder)
            quantizer.setModules(bits, reservoir, tables, huffman)
            tables.setModules(huffman, reservoir, encoder.enc.psy)
            reservoir.setModules(bits)
            huffman.setModules(tables)
            vbrTag.setModules(encoder, bits, version)
            decoder.setModules(decoderInterface, decoderCommon)
            decoderInterface.setModules(vbrTag, decoderCommon)
            return encoder
        }
    }
}
