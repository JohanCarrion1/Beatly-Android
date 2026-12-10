package com.beatly.app.core.data.download

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/** Datos que se escriben dentro de un archivo de audio descargado. */
class AudioTags(
    val title: String,
    val artist: String,
    val album: String? = null,
    val cover: ByteArray? = null,
)

enum class AudioFormat(val extension: String, val mime: String) {
    MP3("mp3", "audio/mpeg"),
    M4A("m4a", "audio/mp4"),
    AAC("aac", "audio/aac"),
    OGG("ogg", "audio/ogg"),
    FLAC("flac", "audio/flac"),
    WAV("wav", "audio/x-wav"),
    WEBM("webm", "audio/webm"),
}

/**
 * Reconoce el formato real de una descarga y escribe los metadatos y la portada DENTRO del archivo,
 * para que cualquier reproductor del teléfono los muestre. MP3 usa una etiqueta ID3v2.3 (aquí) y
 * M4A sus átomos `ilst` ([Mp4Tagger]). Los demás formatos se guardan tal cual.
 */
object AudioTagger {

    /**
     * El formato se decide por el contenido: las URLs de YouTube no traen una extensión fiable.
     * Devuelve null cuando no es audio (una lista HLS/DASH o una página de error en texto).
     */
    fun detect(header: ByteArray): AudioFormat? {
        if (header.size < 4) return null
        fun startsWith(text: String, at: Int = 0) =
            header.size >= at + text.length && text.indices.all { header[at + it] == text[it].code.toByte() }
        val first = header[0].toInt() and 0xFF
        val second = header[1].toInt() and 0xFF
        return when {
            startsWith("#EXT") || startsWith("<") || startsWith("{") -> null
            startsWith("ftyp", 4) -> AudioFormat.M4A
            startsWith("ID3") -> AudioFormat.MP3
            startsWith("OggS") -> AudioFormat.OGG
            startsWith("fLaC") -> AudioFormat.FLAC
            startsWith("RIFF") -> AudioFormat.WAV
            first == 0x1A && second == 0x45 -> AudioFormat.WEBM
            first == 0xFF && (second and 0xF6) == 0xF0 -> AudioFormat.AAC
            first == 0xFF && (second and 0xE0) == 0xE0 -> AudioFormat.MP3
            else -> AudioFormat.M4A
        }
    }

    /** Escribe [source] en [destination] con las etiquetas. False: formato sin soporte o archivo raro. */
    fun tag(format: AudioFormat, source: File, destination: File, tags: AudioTags): Boolean = when (format) {
        AudioFormat.MP3 -> tagMp3(source, destination, tags)
        AudioFormat.M4A -> Mp4Tagger.tag(source, destination, tags)
        else -> false
    }

    /** Checks the MPEG layer after any ID3 tag; some AAC streams also carry ID3 metadata. */
    fun isMp3(source: File): Boolean = RandomAccessFile(source, "r").use { input ->
        input.seek(mp3AudioOffset(input))
        val first = input.read()
        val second = input.read()
        val third = input.read()
        val fourth = input.read()
        first == 0xFF && second and 0xE0 == 0xE0 &&
            second and 0x18 != 0x08 && second and 0x06 == 0x02 &&
            third >= 0 && third and 0xF0 != 0xF0 && third and 0x0C != 0x0C && fourth >= 0
    }

    private fun mp3AudioOffset(input: RandomAccessFile): Long {
        val header = ByteArray(10)
        if (input.length() < header.size) return 0
        input.readFully(header)
        if (String(header, 0, 3, Charsets.US_ASCII) != "ID3") return 0
        val footer = if (header[3].toInt() == 4 && header[5].toInt() and 0x10 != 0) 10 else 0
        val end = 10L + syncsafe(header, 6) + footer
        return if (end < input.length()) end else 0
    }

    private fun tagMp3(source: File, destination: File, tags: AudioTags): Boolean {
        RandomAccessFile(source, "r").use { input ->
            input.seek(mp3AudioOffset(input))
            destination.outputStream().use { output ->
                output.write(id3(tags))
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    output.write(buffer, 0, count)
                }
            }
        }
        return true
    }

    private fun id3(tags: AudioTags): ByteArray {
        val frames = ByteArrayOutputStream()

        fun frame(id: String, payload: ByteArray) {
            // ID3v2.3: id(4) + tamaño(4) + flags(2) + contenido
            frames.write(id.toByteArray(Charsets.US_ASCII))
            frames.write(intBE(payload.size))
            frames.write(byteArrayOf(0, 0))
            frames.write(payload)
        }

        fun textFrame(id: String, text: String) {
            // [codificación 1 = UTF-16 con BOM][BOM][texto][\0\0]
            frame(id, byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE) + byteArrayOf(0, 0))
        }

        if (tags.title.isNotBlank()) textFrame("TIT2", tags.title)
        if (tags.artist.isNotBlank()) textFrame("TPE1", tags.artist)
        if (!tags.album.isNullOrBlank()) textFrame("TALB", tags.album)

        val cover = tags.cover
        if (cover != null && cover.isNotEmpty()) {
            val payload = ByteArrayOutputStream()
            payload.write(0) // codificación ISO-8859-1 para MIME y descripción
            payload.write((if (isPng(cover)) "image/png" else "image/jpeg").toByteArray(Charsets.US_ASCII))
            payload.write(0)
            payload.write(3) // tipo: portada frontal
            payload.write(0) // descripción vacía
            payload.write(cover)
            frame("APIC", payload.toByteArray())
        }

        val body = frames.toByteArray()
        return "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(3, 0, 0) + syncsafeBytes(body.size) + body
    }

    fun isPng(image: ByteArray): Boolean =
        image.size > 8 && image[0] == 0x89.toByte() && image[1] == 0x50.toByte()

    private fun intBE(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte(),
    )

    private fun syncsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or (bytes[offset + 3].toInt() and 0x7F)

    private fun syncsafeBytes(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(), ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(), (value and 0x7F).toByte(),
    )
}
