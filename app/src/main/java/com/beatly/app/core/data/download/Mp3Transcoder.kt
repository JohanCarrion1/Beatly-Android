package com.beatly.app.core.data.download

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteOrder
import kotlin.time.TimeSource

/** Decodes the source with Android and encodes actual MPEG Layer III frames to a temporary file. */
internal object Mp3Transcoder {
    suspend fun convert(source: File, target: File, progress: (Float) -> Unit = {}) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(source.absolutePath)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("El archivo no contiene una pista de audio")
            extractor.selectTrack(index)
            val format = extractor.getTrackFormat(index)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 0L
            val mime = checkNotNull(format.getString(MediaFormat.KEY_MIME))
            val decoder = MediaCodec.createDecoderByType(mime)
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                target.outputStream().buffered().use { output ->
                    decode(extractor, decoder, output) { timestamp ->
                        if (durationUs > 0) progress((timestamp.toFloat() / durationUs).coerceIn(0f, 1f))
                    }
                }
            } finally {
                decoder.release()
            }
        } finally {
            extractor.release()
        }
    }

    private suspend fun decode(
        extractor: MediaExtractor,
        decoder: MediaCodec,
        output: OutputStream,
        progress: (Long) -> Unit,
    ) {
        var encoder: Mp3PcmEncoder? = null
        val info = MediaCodec.BufferInfo()
        var inputEnded = false
        var outputEnded = false
        var lastProgress = TimeSource.Monotonic.markNow()
        try {
            while (!outputEnded) {
                currentCoroutineContext().ensureActive()
                if (!inputEnded) {
                    val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        inputEnded = queueInput(extractor, decoder, index)
                        lastProgress = TimeSource.Monotonic.markNow()
                    }
                }

                val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                if (index >= 0) {
                    try {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val active = encoder ?: createEncoder(decoder.outputFormat, output).also { encoder = it }
                            val data = checkNotNull(decoder.getOutputBuffer(index))
                            data.limit(info.offset + info.size)
                            data.position(info.offset)
                            active.write(data.order(ByteOrder.nativeOrder()))
                            progress(info.presentationTimeUs)
                        }
                        outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    } finally {
                        decoder.releaseOutputBuffer(index, false)
                    }
                    lastProgress = TimeSource.Monotonic.markNow()
                }
                if (lastProgress.elapsedNow().inWholeSeconds > 20) throw IOException("El decodificador dejó de responder")
            }
            encoder?.finish() ?: throw IOException("La canción no contiene audio reproducible")
        } finally {
            encoder?.close()
        }
    }

    private fun queueInput(extractor: MediaExtractor, decoder: MediaCodec, index: Int): Boolean {
        val input = checkNotNull(decoder.getInputBuffer(index))
        input.clear()
        val bytes = extractor.readSampleData(input, 0)
        if (bytes < 0) {
            decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        decoder.queueInputBuffer(index, 0, bytes, extractor.sampleTime, 0)
        extractor.advance()
        return false
    }

    private fun createEncoder(format: MediaFormat, output: OutputStream): Mp3PcmEncoder {
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        if (encoding != AudioFormat.ENCODING_PCM_16BIT && encoding != AudioFormat.ENCODING_PCM_FLOAT) {
            throw IOException("Formato PCM no compatible con la exportación a MP3")
        }
        return Mp3PcmEncoder(
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
            floatingPoint = encoding == AudioFormat.ENCODING_PCM_FLOAT,
            output = output,
        )
    }

    private const val TIMEOUT_US = 10_000L
}
