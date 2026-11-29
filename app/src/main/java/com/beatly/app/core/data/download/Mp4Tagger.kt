package com.beatly.app.core.data.download

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Escribe título, artista, álbum y portada en un M4A: átomos de `moov/udta/meta/ilst`, creándolos si
 * no existen (los audios de YouTube no suelen traerlos).
 *
 * Al crecer `moov`, todo lo que va después se desplaza, así que también se corrigen las posiciones
 * absolutas que apuntan a esos datos (`stco`, `co64`, `tfhd` y `tfra`). Sin eso el audio queda roto.
 */
object Mp4Tagger {

    /** Un M4A "troceado" (DASH, como el de YouTube): muchos reproductores no lo llevan bien. */
    fun isFragmented(file: File): Boolean = RandomAccessFile(file, "r").use { input ->
        topLevel(input)?.any { it.type == "moof" } == true
    }

    /** Devuelve false, sin tocar [source], cuando el archivo no tiene una estructura que se entienda. */
    fun tag(source: File, destination: File, tags: AudioTags): Boolean {
        RandomAccessFile(source, "r").use { input ->
            val boxes = topLevel(input) ?: return false
            if (boxes.firstOrNull()?.type != "ftyp") return false
            val moov = boxes.singleOrNull { it.type == "moov" } ?: return false
            if (moov.header != 8 || moov.size > MAX_METADATA) return false
            val original = input.read(moov)
            val rebuilt = rebuildMoov(original, items(tags)) ?: return false
            val moovEnd = moov.offset + moov.size
            val shift = Shift(moovEnd, (rebuilt.size - original.size).toLong())
            if (!shiftChunkOffsets(rebuilt, 8, rebuilt.size, shift)) return false

            destination.outputStream().buffered().use { output ->
                input.copyTo(output, 0, moov.offset)
                output.write(rebuilt)
                var copied = moovEnd
                boxes.filter { it.offset >= moovEnd }.forEach { box ->
                    if ((box.type == "moof" || box.type == "mfra") && box.size <= MAX_METADATA) {
                        val bytes = input.read(box)
                        if (box.type == "moof") shiftFragment(bytes, box.header, shift)
                        else shiftRandomAccess(bytes, box.header, shift)
                        output.write(bytes)
                    } else {
                        input.copyTo(output, box.offset, box.size)
                    }
                    copied = box.offset + box.size
                }
                input.copyTo(output, copied, input.length() - copied)
            }
        }
        return true
    }

    // ---- Metadatos ----

    private fun items(tags: AudioTags): List<Pair<String, ByteArray>> = buildList {
        fun text(type: String, value: String?) {
            if (!value.isNullOrBlank()) add(type to item(type, TYPE_UTF8, value.toByteArray(Charsets.UTF_8)))
        }
        text("©nam", tags.title)
        text("©ART", tags.artist)
        text("©alb", tags.album)
        val cover = tags.cover
        if (cover != null && cover.isNotEmpty()) {
            val kind = if (AudioTagger.isPng(cover)) TYPE_PNG else TYPE_JPEG
            add("covr" to item("covr", kind, cover))
        }
    }

    /** `[tamaño][nombre] [tamaño]["data"][tipo][idioma][valor]` */
    private fun item(type: String, kind: Int, value: ByteArray): ByteArray =
        box(type, box("data", intBytes(kind) + intBytes(0) + value))

    private fun rebuildMoov(moov: ByteArray, items: List<Pair<String, ByteArray>>): ByteArray? {
        val children = children(moov, 8, moov.size) ?: return null
        if (children.none { it.type == "trak" }) return null
        val udta = children.firstOrNull { it.type == "udta" }
        val payload = ByteArrayOutputStream()
        children.forEach { child ->
            if (child === udta) payload.write(rebuildUdta(child.payload(moov), items))
            else payload.write(child.whole(moov))
        }
        if (udta == null) payload.write(rebuildUdta(null, items))
        return box("moov", payload.toByteArray())
    }

    private fun rebuildUdta(udta: ByteArray?, items: List<Pair<String, ByteArray>>): ByteArray {
        val children = udta?.let { children(it, 0, it.size) }.orEmpty()
        val meta = children.firstOrNull { it.type == "meta" }
        val payload = ByteArrayOutputStream()
        children.filter { it.type != "meta" }.forEach { payload.write(it.whole(udta!!)) }
        payload.write(rebuildMeta(meta?.payload(udta!!), items))
        return box("udta", payload.toByteArray())
    }

    private fun rebuildMeta(meta: ByteArray?, items: List<Pair<String, ByteArray>>): ByteArray {
        var kept = emptyList<Box>()
        if (meta != null && meta.size >= 8) {
            // QuickTime omite los 4 bytes de versión que sí lleva el formato estándar.
            val start = if (String(meta, 4, 4, Charsets.ISO_8859_1) == "hdlr") 0 else 4
            val children = children(meta, start, meta.size).orEmpty()
            val handler = children.firstOrNull { it.type == "hdlr" }?.payload(meta)
            // Solo la lista "mdir" (estilo iTunes) se puede ampliar; cualquier otra se reemplaza.
            if (handler != null && handler.size >= 12 && String(handler, 8, 4, Charsets.ISO_8859_1) == "mdir") {
                kept = children
            }
        }
        val ilst = kept.firstOrNull { it.type == "ilst" }?.payload(meta!!)
        val replaced = items.map { it.first }.toSet()
        val list = ByteArrayOutputStream()
        ilst?.let { old ->
            children(old, 0, old.size).orEmpty().filter { it.type !in replaced }
                .forEach { list.write(it.whole(old)) }
        }
        items.forEach { list.write(it.second) }

        val payload = ByteArrayOutputStream()
        payload.write(ByteArray(4))
        val others = kept.filter { it.type != "ilst" }
        if (others.none { it.type == "hdlr" }) {
            payload.write(box("hdlr", ByteArray(8) + "mdirappl".toByteArray(Charsets.US_ASCII) + ByteArray(9)))
        }
        others.forEach { payload.write(it.whole(meta!!)) }
        payload.write(box("ilst", list.toByteArray()))
        return box("meta", payload.toByteArray())
    }

    // ---- Posiciones absolutas ----

    private class Shift(val from: Long, val delta: Long) {
        fun apply(position: Long): Long = if (position >= from) position + delta else position
    }

    private fun shiftChunkOffsets(data: ByteArray, from: Int, to: Int, shift: Shift): Boolean {
        val children = children(data, from, to) ?: return false
        return children.all { child ->
            val start = child.start + child.header
            when (child.type) {
                "trak", "mdia", "minf", "stbl" -> shiftChunkOffsets(data, start, child.end, shift)
                "stco", "co64" -> {
                    val width = if (child.type == "stco") 4 else 8
                    val buffer = ByteBuffer.wrap(data)
                    if (child.end - start < 8) return@all false
                    val count = buffer.getInt(start + 4).toLong() and 0xFFFFFFFFL
                    if (start + 8 + count * width > child.end) return@all false
                    (0 until count.toInt()).all { index ->
                        val at = start + 8 + index * width
                        if (width == 8) {
                            buffer.putLong(at, shift.apply(buffer.getLong(at)))
                            true
                        } else {
                            val moved = shift.apply(buffer.getInt(at).toLong() and 0xFFFFFFFFL)
                            buffer.putInt(at, moved.toInt())
                            moved in 0..0xFFFFFFFFL
                        }
                    }
                }
                else -> true
            }
        }
    }

    /** `moof/traf/tfhd` puede guardar la posición absoluta de sus datos. */
    private fun shiftFragment(moof: ByteArray, header: Int, shift: Shift) {
        val buffer = ByteBuffer.wrap(moof)
        children(moof, header, moof.size).orEmpty().filter { it.type == "traf" }.forEach { traf ->
            children(moof, traf.start + traf.header, traf.end).orEmpty().filter { it.type == "tfhd" }.forEach { tfhd ->
                val start = tfhd.start + tfhd.header
                val hasBaseOffset = tfhd.end - start >= 16 && buffer.getInt(start) and 1 != 0
                if (hasBaseOffset) buffer.putLong(start + 8, shift.apply(buffer.getLong(start + 8)))
            }
        }
    }

    /** `mfra/tfra` es el índice para saltar: apunta a cada `moof` por su posición. */
    private fun shiftRandomAccess(mfra: ByteArray, header: Int, shift: Shift) {
        val buffer = ByteBuffer.wrap(mfra)
        children(mfra, header, mfra.size).orEmpty().filter { it.type == "tfra" }.forEach { tfra ->
            val start = tfra.start + tfra.header
            if (tfra.end - start < 16) return@forEach
            val long = mfra[start].toInt() == 1
            val sizes = buffer.getInt(start + 8)
            val extra = ((sizes shr 4) and 3) + ((sizes shr 2) and 3) + (sizes and 3) + 3
            val entry = (if (long) 16 else 8) + extra
            var at = start + 16
            var remaining = buffer.getInt(start + 12)
            while (remaining-- > 0 && at + entry <= tfra.end) {
                if (long) {
                    buffer.putLong(at + 8, shift.apply(buffer.getLong(at + 8)))
                } else {
                    buffer.putInt(at + 4, shift.apply(buffer.getInt(at + 4).toLong() and 0xFFFFFFFFL).toInt())
                }
                at += entry
            }
        }
    }

    // ---- Lectura de átomos: tamaño(4) + tipo(4) [+ tamaño largo(8)] + contenido ----

    private class Box(val type: String, val start: Int, val end: Int, val header: Int) {
        fun whole(data: ByteArray): ByteArray = data.copyOfRange(start, end)
        fun payload(data: ByteArray): ByteArray = data.copyOfRange(start + header, end)
    }

    private class FileBox(val type: String, val offset: Long, val size: Long, val header: Int)

    /** Los hijos entre [from] y [to]; null si algún tamaño no cuadra. */
    private fun children(data: ByteArray, from: Int, to: Int): List<Box>? {
        val result = ArrayList<Box>()
        val buffer = ByteBuffer.wrap(data)
        var offset = from
        while (offset + 8 <= to) {
            var size = buffer.getInt(offset).toLong() and 0xFFFFFFFFL
            var header = 8
            if (size == 1L) {
                if (offset + 16 > to) return null
                size = buffer.getLong(offset + 8)
                header = 16
            } else if (size == 0L) {
                size = (to - offset).toLong()
            }
            if (size < header || size > to - offset) return null
            val end = offset + size.toInt()
            result += Box(String(data, offset + 4, 4, Charsets.ISO_8859_1), offset, end, header)
            offset = end
        }
        return result
    }

    private fun topLevel(input: RandomAccessFile): List<FileBox>? {
        val result = ArrayList<FileBox>()
        val length = input.length()
        var offset = 0L
        val type = ByteArray(4)
        while (offset + 8 <= length) {
            input.seek(offset)
            var size = input.readInt().toLong() and 0xFFFFFFFFL
            input.readFully(type)
            var header = 8
            if (size == 1L) {
                if (offset + 16 > length) return null
                size = input.readLong()
                header = 16
            } else if (size == 0L) {
                size = length - offset
            }
            // Un tamaño mayor que lo que queda significa que el archivo está cortado.
            if (size < header || size > length - offset) return null
            result += FileBox(String(type, Charsets.ISO_8859_1), offset, size, header)
            offset += size
        }
        return result
    }

    private fun RandomAccessFile.read(box: FileBox): ByteArray {
        seek(box.offset)
        return ByteArray(box.size.toInt()).also { readFully(it) }
    }

    private fun RandomAccessFile.copyTo(output: OutputStream, from: Long, count: Long) {
        seek(from)
        val buffer = ByteArray(64 * 1024)
        var remaining = count
        while (remaining > 0) {
            val read = read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (read == -1) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun box(type: String, payload: ByteArray): ByteArray =
        intBytes(payload.size + 8) + type.toByteArray(Charsets.ISO_8859_1) + payload

    private fun intBytes(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()

    private const val MAX_METADATA = 32L * 1024 * 1024
    private const val TYPE_UTF8 = 1
    private const val TYPE_JPEG = 13
    private const val TYPE_PNG = 14
}
