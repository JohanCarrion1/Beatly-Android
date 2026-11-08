package com.beatly.app.core.data.download

import java.io.ByteArrayOutputStream

/**
 * Escribe los metadatos de la canción (título, artista, álbum y PORTADA) DENTRO del archivo de
 * audio descargado, para que cualquier reproductor del teléfono (Samsung Music, Poweramp,
 * Spotify...) la muestre con su portada y su información.
 *
 * - MP3: antepone una etiqueta ID3v2.3 con TIT2/TPE1/TALB y la portada (APIC).
 * - M4A: inserta la portada como átomo "covr" dentro de moov/udta/meta/ilst (la estructura típica
 *   de los streams de YouTube), agrandando los contenedores del camino.
 * - Otros formatos (WebM/Opus): no se tocan.
 *
 * Todo se ejecuta envuelto en runCatching desde el llamador: si el etiquetado falla para algún
 * archivo raro, la descarga se guarda igual (sin portada) en vez de perderse.
 */
object AudioTagger {

    fun isMp3(bytes: ByteArray): Boolean =
        (bytes.size > 3 && bytes[0] == 0x49.toByte() && bytes[1] == 0x44.toByte() && bytes[2] == 0x33.toByte()) ||
            (bytes.size > 2 && bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0)

    fun isM4a(bytes: ByteArray): Boolean =
        bytes.size > 12 && String(bytes, 4, 4, Charsets.US_ASCII) == "ftyp"

    fun tagMp3(
        bytes: ByteArray,
        title: String,
        artist: String,
        album: String?,
        cover: ByteArray?,
    ): ByteArray {
        val audio = if (hasId3Header(bytes)) {
            val existing = syncsafe(bytes, 6)
            if (existing in 0..(bytes.size - 10)) bytes.copyOfRange(10 + existing, bytes.size) else bytes
        } else {
            bytes
        }

        val frames = ByteArrayOutputStream()

        fun textFrame(id: String, text: String) {
            // ID3v2.3: id(4) + tamaño(4) + flags(2) + [encoding 0x01=UTF-16 con BOM][BOM][texto][\0\0]
            val value = text.toByteArray(Charsets.UTF_16LE)
            val payload = ByteArray(value.size + 5)
            payload[0] = 0x01
            payload[1] = 0xFF.toByte()
            payload[2] = 0xFE.toByte()
            System.arraycopy(value, 0, payload, 3, value.size)
            frames.write(id.toByteArray(Charsets.US_ASCII))
            frames.write(intBE(payload.size))
            frames.write(byteArrayOf(0, 0))
            frames.write(payload)
        }

        if (title.isNotBlank()) textFrame("TIT2", title)
        if (artist.isNotBlank()) textFrame("TPE1", artist)
        if (!album.isNullOrBlank()) textFrame("TALB", album)

        if (cover != null && cover.isNotEmpty()) {
            val payload = ByteArrayOutputStream()
            payload.write(0x00) // encoding ISO-8859-1 para MIME/descripción
            payload.write(mimeOf(cover).toByteArray(Charsets.US_ASCII))
            payload.write(0)
            payload.write(0x03) // tipo: portada frontal
            payload.write(0) // descripción vacía
            payload.write(cover)
            frames.write("APIC".toByteArray(Charsets.US_ASCII))
            val bytes = payload.toByteArray()
            frames.write(intBE(bytes.size))
            frames.write(byteArrayOf(0, 0))
            frames.write(bytes)
        }

        val frameBytes = frames.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("ID3".toByteArray(Charsets.US_ASCII))
        out.write(3)
        out.write(0)
        out.write(0)
        out.write(syncsafeBE(frameBytes.size))
        out.write(frameBytes)
        out.write(audio)
        return out.toByteArray()
    }

    fun tagM4a(bytes: ByteArray, cover: ByteArray): ByteArray? {
        if (!isM4a(bytes) || cover.isEmpty()) return null
        val moov = findTopLevel(bytes, "moov") ?: return null
        val udta = findChild(bytes, moov, "udta") ?: return null
        val meta = findChild(bytes, udta, "meta") ?: return null
        val ilst = findChild(bytes, Atom(meta.start + 4, meta.size - 4), "ilst") ?: return null

        val covr = atom("covr", dataAtom(cover))
        val delta = covr.size
        val insertAt = ilst.end
        val out = ByteArray(bytes.size + delta)
        System.arraycopy(bytes, 0, out, 0, insertAt)
        System.arraycopy(covr, 0, out, insertAt, delta)
        System.arraycopy(bytes, insertAt, out, insertAt + delta, bytes.size - insertAt)
        grow(out, ilst.start, delta)
        grow(out, meta.start, delta)
        grow(out, udta.start, delta)
        grow(out, moov.start, delta)
        return out
    }

    private fun hasId3Header(bytes: ByteArray): Boolean =
        bytes.size > 10 && String(bytes, 0, 3, Charsets.US_ASCII) == "ID3"

    private fun mimeOf(cover: ByteArray): String =
        if (cover.size > 8 && cover[0] == 0x89.toByte() && cover[1] == 0x50.toByte()) "image/png" else "image/jpeg"

    /** Un átomo MP4: tamaño(4) + tipo(4) + contenido. [start] apunta al tamaño, [size] incluye la cabecera. */
    private class Atom(val start: Int, val size: Int) {
        val end: Int get() = start + size
    }

    private fun findTopLevel(bytes: ByteArray, name: String): Atom? {
        var offset = 0
        while (offset + 8 <= bytes.size) {
            val size = u32(bytes, offset)
            if (size < 8) return null
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            if (type == name) return Atom(offset, size)
            offset += size
        }
        return null
    }

    private fun findChild(bytes: ByteArray, parent: Atom, name: String): Atom? {
        var offset = parent.start + 8
        val end = parent.end
        while (offset + 8 <= end && offset + 8 <= bytes.size) {
            val size = u32(bytes, offset)
            if (size < 8) return null
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            if (type == name) return Atom(offset, size)
            offset += size
        }
        return null
    }

    private fun atom(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(intBE(payload.size + 8))
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(payload)
        return out.toByteArray()
    }

    private fun dataAtom(cover: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("data".toByteArray(Charsets.US_ASCII))
        out.write(intBE(cover.size + 8))
        out.write(byteArrayOf(0, 0, 0, 0))
        out.write(cover)
        return out.toByteArray()
    }

    private fun grow(bytes: ByteArray, atomStart: Int, delta: Int) {
        val updated = u32(bytes, atomStart) + delta
        System.arraycopy(intBE(updated), 0, bytes, atomStart, 4)
    }

    private fun u32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or (bytes[offset + 3].toInt() and 0xFF)

    private fun intBE(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte(),
    )

    private fun syncsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or (bytes[offset + 3].toInt() and 0x7F)

    private fun syncsafeBE(value: Int): ByteArray = intBE(
        (((value shr 21) and 0x7F) shl 24) or (((value shr 14) and 0x7F) shl 16) or
            (((value shr 7) and 0x7F) shl 8) or (value and 0x7F),
    )
}
