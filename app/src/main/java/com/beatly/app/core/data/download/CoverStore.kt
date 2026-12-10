package com.beatly.app.core.data.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Portadas guardadas en el teléfono para ver las descargas sin conexión. No se borran al quitar una
 * descarga: ocupan muy poco y la canción puede seguir apuntando a ellas desde una playlist.
 */
class CoverStore(private val directory: File) {
    private val version = MutableStateFlow(0)

    /** Cambia cada vez que se guarda una portada. */
    val changes: StateFlow<Int> = version

    fun save(trackId: String, image: ByteArray) {
        require(image.isNotEmpty())
        directory.mkdirs()
        val target = file(trackId)
        val temp = File.createTempFile("cover-", ".part", directory)
        try {
            temp.writeBytes(image)
            if (!temp.renameTo(target)) throw IOException("No se pudo guardar la portada")
            version.update { it + 1 }
        } finally {
            temp.delete()
        }
    }

    fun read(trackId: String): ByteArray? = file(trackId).takeIf { it.length() > 0 }?.readBytes()

    fun uriFor(trackId: String): String? =
        file(trackId).takeIf { it.length() > 0 }?.let { "file://${it.absolutePath}" }

    private fun file(trackId: String): File {
        val name = MessageDigest.getInstance("SHA-1").digest(trackId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$name.jpg")
    }
}
