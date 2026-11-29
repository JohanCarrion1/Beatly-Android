package com.beatly.app.core.data.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer

/**
 * Convierte un M4A troceado (DASH) en un M4A normal copiando el audio sin recodificarlo, con las
 * herramientas de Android. Así lo abren bien los demás reproductores del teléfono.
 */
object Mp4Remuxer {

    /** False si no se pudo convertir por completo; en ese caso se usa el archivo original. */
    fun remux(source: File, destination: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(source.absolutePath)
            val index = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            val format = extractor.getTrackFormat(index)
            extractor.selectTrack(index)
            val output = MediaMuxer(destination.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = output
            val track = output.addTrack(format)
            output.start()
            val declared = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } else {
                0
            }
            val buffer = ByteBuffer.allocate(maxOf(declared, MIN_BUFFER))
            val info = MediaCodec.BufferInfo()
            var lastTime = -1L
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                lastTime = extractor.sampleTime
                val sync = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, size, lastTime, if (sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                output.writeSampleData(track, buffer, info)
                extractor.advance()
            }
            output.stop()
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            // Nunca se cambia el original por una copia a la que le falte parte de la canción.
            lastTime >= 0 && lastTime >= duration * 9 / 10 && destination.length() >= source.length() * 8 / 10
        } catch (error: Exception) {
            Log.w("BeatlyDownload", "No se pudo convertir el M4A: ${error.message}")
            false
        } finally {
            runCatching { muxer?.release() }
            extractor.release()
        }
    }

    private const val MIN_BUFFER = 1024 * 1024
}
